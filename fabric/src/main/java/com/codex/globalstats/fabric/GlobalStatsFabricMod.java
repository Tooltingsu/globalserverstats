package com.codex.globalstats.fabric;

import com.codex.globalstats.common.StatMetric;
import com.codex.globalstats.common.StatsHttpClient;
import com.codex.globalstats.common.StatsReporter;
import com.codex.globalstats.common.UsercacheNames;
import com.codex.globalstats.common.VanillaStatsImporter;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class GlobalStatsFabricMod implements ModInitializer {
    public static final String MOD_ID = "globalserverstats_fabric";

    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final Map<UUID, PositionSnapshot> LAST_POSITIONS = new ConcurrentHashMap<>();
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "GlobalServerStats-Fabric-Sender");
        thread.setDaemon(true);
        return thread;
    });

    private static FabricConfig config;
    private static StatsReporter reporter;
    private static int ticks;
    private static int onlineTicks;
    private static long lastFlushWarningMillis;
    private static Path vanillaImportMarkerToWrite;
    private static Map<UUID, String> usercacheNames = Map.of();

    @Override
    public void onInitialize() {
        try {
            config = FabricConfig.load(FabricLoader.getInstance().getConfigDir().resolve("global-server-stats.properties"));
        } catch (IOException e) {
            throw new IllegalStateException("Could not load GlobalServerStats Fabric config", e);
        }

        StatsHttpClient client = new StatsHttpClient(URI.create(config.proxyUrl()), config.token());
        reporter = new StatsReporter(config.serverId(), client, Duration.ofMillis(config.requestTimeoutMillis()));
        int queuedNameUpdates = syncUsercacheNames();
        runVanillaImportIfEnabled();
        if (queuedNameUpdates > 0) {
            flushBlocking();
        }

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            LAST_POSITIONS.put(handler.player.getUuid(), snapshot(handler.player));
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            flushAsync();
            LAST_POSITIONS.remove(handler.player.getUuid());
        });

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (!world.isClient() && player instanceof ServerPlayerEntity serverPlayer) {
                add(serverPlayer, StatMetric.BLOCKS_BROKEN, 1L);
            }
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            if (entity instanceof ServerPlayerEntity serverPlayer) {
                add(serverPlayer, StatMetric.DEATHS, 1L);
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (config.movementEnabled()) {
                tickMovement(server);
            }
            tickOnlineTime(server);
            ticks++;
            if (ticks >= config.flushIntervalTicks()) {
                ticks = 0;
                flushAsync();
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            flushBlocking();
            EXECUTOR.shutdownNow();
        });
    }

    public static void recordPlaced(PlayerEntity player) {
        if (player instanceof ServerPlayerEntity serverPlayer) {
            add(serverPlayer, StatMetric.BLOCKS_PLACED, 1L);
        }
    }

    private static void add(ServerPlayerEntity player, StatMetric metric, long delta) {
        if (reporter != null) {
            reporter.add(player.getUuid(), player.getName().getString(), metric, delta);
        }
    }

    private static void tickMovement(MinecraftServer server) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            PositionSnapshot current = snapshot(player);
            PositionSnapshot previous = LAST_POSITIONS.put(player.getUuid(), current);
            if (previous == null || previous.world() != current.world()) {
                continue;
            }
            if (!config.countSpectator() && player.interactionManager.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            if (!config.countVehicles() && player.hasVehicle()) {
                continue;
            }

            double distance = previous.position().distanceTo(current.position());
            if (distance <= 0.0D || distance > config.maxDistancePerTick()) {
                continue;
            }

            add(player, StatMetric.MOVE_CM, Math.round(distance * 100.0D));
        }
    }

    private static void tickOnlineTime(MinecraftServer server) {
        onlineTicks++;
        if (onlineTicks < 20) {
            return;
        }
        onlineTicks = 0;
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            add(player, StatMetric.ONLINE_SECONDS, 1L);
        }
    }

    private static void flushAsync() {
        EXECUTOR.execute(GlobalStatsFabricMod::flushBlocking);
    }

    private static void flushBlocking() {
        if (reporter == null) {
            return;
        }
        StatsReporter.FlushResult result = reporter.flushOnce();
        if (result.attempted() && !result.success()) {
            long now = System.currentTimeMillis();
            if (now - lastFlushWarningMillis > 30_000L) {
                lastFlushWarningMillis = now;
                LOGGER.warn("Could not send stats to Velocity: {}", result.errorMessage());
            }
        } else if (result.attempted() && result.success() && vanillaImportMarkerToWrite != null) {
            markVanillaImportComplete(vanillaImportMarkerToWrite);
            vanillaImportMarkerToWrite = null;
        }
    }

    private static PositionSnapshot snapshot(ServerPlayerEntity player) {
        return new PositionSnapshot(
                player.getCommandSource().getWorld().getRegistryKey(),
                new Vec3d(player.getX(), player.getY(), player.getZ())
        );
    }

    private static void runVanillaImportIfEnabled() {
        if (!config.vanillaImportEnabled()) {
            return;
        }

        Path marker = resolveGamePath(config.vanillaImportMarkerFile());
        if (Files.exists(marker)) {
            LOGGER.info("Vanilla stats import already completed; marker exists at {}", marker);
            return;
        }

        VanillaStatsImporter.ImportResult imported = VanillaStatsImporter.ImportResult.empty();
        for (String configuredDir : config.vanillaImportStatsDirs()) {
            Path statsDirectory = resolveGamePath(configuredDir).normalize();
            try {
                VanillaStatsImporter.ImportResult result = VanillaStatsImporter.importDirectory(
                        statsDirectory,
                        reporter,
                        GlobalStatsFabricMod::resolveCachedName,
                        GlobalStatsFabricMod::isBlockStatistic
                );
                imported = imported.plus(result);
                if (!result.isEmpty()) {
                    LOGGER.info("Queued vanilla stats from {} for {} players; skipped={}", statsDirectory, result.players(), result.skippedPlayers());
                }
            } catch (IOException e) {
                LOGGER.warn("Could not import vanilla stats from {}: {}", statsDirectory, e.getMessage());
            }
        }

        if (imported.isEmpty()) {
            LOGGER.info("No vanilla stats were imported; skipped={}", imported.skippedPlayers());
            markVanillaImportComplete(marker);
            return;
        }

        LOGGER.info("Queued vanilla stats import: players={}, skipped={}, broken={}, placed={}, move_cm={}, deaths={}, online_seconds={}",
                imported.players(), imported.skippedPlayers(), imported.blocksBroken(), imported.blocksPlaced(), imported.moveCentimeters(), imported.deaths(), imported.onlineSeconds());
        vanillaImportMarkerToWrite = marker;
        flushBlocking();
    }

    private static boolean isBlockStatistic(String identifier) {
        Identifier id = Identifier.tryParse(identifier);
        return id != null && Registries.BLOCK.containsId(id);
    }

    private static int syncUsercacheNames() {
        Path usercache = FabricLoader.getInstance().getGameDir().resolve("usercache.json");
        try {
            usercacheNames = UsercacheNames.load(usercache);
        } catch (IOException e) {
            LOGGER.warn("Could not read usercache names from {}: {}", usercache, e.getMessage());
            usercacheNames = Map.of();
            return 0;
        }
        for (Map.Entry<UUID, String> entry : usercacheNames.entrySet()) {
            reporter.updateName(entry.getKey(), entry.getValue());
        }
        if (!usercacheNames.isEmpty()) {
            LOGGER.info("Queued {} usercache name updates for Velocity.", usercacheNames.size());
        }
        return usercacheNames.size();
    }

    private static String resolveCachedName(UUID playerId) {
        String cached = usercacheNames.get(playerId);
        return cached == null || cached.isBlank() ? playerId.toString() : cached;
    }

    private static Path resolveGamePath(String value) {
        Path path = Path.of(value);
        if (path.isAbsolute()) {
            return path;
        }
        return FabricLoader.getInstance().getGameDir().resolve(path);
    }

    private static void markVanillaImportComplete(Path marker) {
        try {
            Files.createDirectories(marker.getParent());
            Files.writeString(marker, "Vanilla stats imported.\n");
            LOGGER.info("Vanilla stats import marker written: {}", marker);
        } catch (IOException e) {
            LOGGER.warn("Could not write vanilla stats import marker {}: {}", marker, e.getMessage());
        }
    }

    private record PositionSnapshot(RegistryKey<World> world, Vec3d position) {
    }

    private record FabricConfig(
            String serverId,
            String proxyUrl,
            String token,
            long requestTimeoutMillis,
            int flushIntervalTicks,
            boolean movementEnabled,
            boolean countSpectator,
            boolean countVehicles,
            double maxDistancePerTick,
            boolean vanillaImportEnabled,
            String vanillaImportMarkerFile,
            List<String> vanillaImportStatsDirs
    ) {
        static FabricConfig load(Path file) throws IOException {
            Properties defaults = defaults();
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                try (OutputStream out = Files.newOutputStream(file)) {
                    defaults.store(out, "GlobalServerStats Fabric config");
                }
            }
            Properties properties = new Properties(defaults);
            try (InputStream in = Files.newInputStream(file)) {
                properties.load(in);
            }
            return new FabricConfig(
                    properties.getProperty("server-id", "fabric-survival"),
                    properties.getProperty("proxy-url", "http://127.0.0.1:25765"),
                    properties.getProperty("token", "change-me"),
                    parseLong(properties.getProperty("request-timeout-millis"), 3000L),
                    Math.max(20, (int) parseLong(properties.getProperty("flush-interval-ticks"), 100L)),
                    parseBoolean(properties.getProperty("movement.enabled"), true),
                    parseBoolean(properties.getProperty("movement.count-spectator"), false),
                    parseBoolean(properties.getProperty("movement.count-vehicles"), false),
                    Math.max(1.0D, parseDouble(properties.getProperty("movement.max-distance-per-tick"), 32.0D)),
                    parseBoolean(properties.getProperty("vanilla-import.enabled"), true),
                    properties.getProperty("vanilla-import.marker-file", "config/global-server-stats-vanilla-import.done"),
                    parseList(properties.getProperty("vanilla-import.stats-dirs", "world/stats"))
            );
        }

        private static Properties defaults() {
            Properties properties = new Properties();
            properties.setProperty("server-id", "fabric-survival");
            properties.setProperty("proxy-url", "http://127.0.0.1:25765");
            properties.setProperty("token", "change-me");
            properties.setProperty("request-timeout-millis", "3000");
            properties.setProperty("flush-interval-ticks", "100");
            properties.setProperty("movement.enabled", "true");
            properties.setProperty("movement.count-spectator", "false");
            properties.setProperty("movement.count-vehicles", "false");
            properties.setProperty("movement.max-distance-per-tick", "32.0");
            properties.setProperty("vanilla-import.enabled", "true");
            properties.setProperty("vanilla-import.marker-file", "config/global-server-stats-vanilla-import.done");
            properties.setProperty("vanilla-import.stats-dirs", "world/stats");
            return properties;
        }

        private static List<String> parseList(String value) {
            List<String> values = new ArrayList<>();
            if (value == null || value.isBlank()) {
                return List.of("world/stats");
            }
            for (String part : value.split(",")) {
                String trimmed = part.trim();
                if (!trimmed.isBlank()) {
                    values.add(trimmed);
                }
            }
            return values.isEmpty() ? List.of("world/stats") : List.copyOf(values);
        }

        private static boolean parseBoolean(String value, boolean fallback) {
            if (value == null) {
                return fallback;
            }
            return Boolean.parseBoolean(value);
        }

        private static long parseLong(String value, long fallback) {
            try {
                return Long.parseLong(value);
            } catch (NumberFormatException e) {
                return fallback;
            }
        }

        private static double parseDouble(String value, double fallback) {
            try {
                return Double.parseDouble(value);
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
    }
}
