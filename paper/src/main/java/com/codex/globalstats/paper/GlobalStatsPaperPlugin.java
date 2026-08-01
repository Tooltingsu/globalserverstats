package com.codex.globalstats.paper;

import com.codex.globalstats.common.StatMetric;
import com.codex.globalstats.common.StatsHttpClient;
import com.codex.globalstats.common.StatsReporter;
import com.codex.globalstats.common.StatsSnapshot;
import com.codex.globalstats.common.TopEntry;
import com.codex.globalstats.common.UsercacheNames;
import com.codex.globalstats.common.VanillaStatsImporter;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class GlobalStatsPaperPlugin extends JavaPlugin implements Listener {
    private StatsReporter reporter;
    private StatsHttpClient httpClient;
    private MovementSettings movementSettings;
    private HologramWall hologramWall;
    private long lastFlushWarningMillis;
    private Path vanillaImportMarkerToWrite;
    private Map<UUID, String> usercacheNames = Map.of();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadLocalSettings();
        int queuedNameUpdates = syncUsercacheNames();
        runVanillaImportIfEnabled();
        if (queuedNameUpdates > 0) {
            flushStats();
        }
        getServer().getPluginManager().registerEvents(this, this);

        long flushIntervalTicks = Math.max(20L, getConfig().getLong("flush-interval-ticks", 100L));
        getServer().getScheduler().runTaskTimer(this, this::tickOnlineTime, 20L, 20L);
        getServer().getScheduler().runTaskTimerAsynchronously(this, this::flushStats, flushIntervalTicks, flushIntervalTicks);

        if (hologramWall != null && hologramWall.enabled()) {
            long refreshTicks = Math.max(20L, getConfig().getLong("hologram.refresh-seconds", 5L) * 20L);
            getServer().getScheduler().runTaskTimerAsynchronously(this, hologramWall::fetchSnapshot, 20L, refreshTicks);
            getServer().getScheduler().runTaskTimer(this, hologramWall::tick, 40L, 20L);
        }
    }

    @Override
    public void onDisable() {
        if (hologramWall != null) {
            hologramWall.remove();
        }
        if (reporter != null) {
            flushStats();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        add(event.getPlayer(), StatMetric.BLOCKS_BROKEN, 1L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        add(event.getPlayer(), StatMetric.BLOCKS_PLACED, 1L);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        add(event.getEntity(), StatMetric.DEATHS, 1L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!movementSettings.enabled() || event instanceof PlayerTeleportEvent) {
            return;
        }

        Player player = event.getPlayer();
        if (!movementSettings.countSpectator() && player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (!movementSettings.countVehicles() && player.isInsideVehicle()) {
            return;
        }

        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || from.getWorld() == null || !from.getWorld().equals(to.getWorld())) {
            return;
        }

        double distance = from.distance(to);
        if (distance <= 0.0D || distance > movementSettings.maxDistancePerEvent()) {
            return;
        }

        long centimeters = Math.round(distance * 100.0D);
        add(player, StatMetric.MOVE_CM, centimeters);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        flushStats();
    }

    private void tickOnlineTime() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            add(player, StatMetric.ONLINE_SECONDS, 1L);
        }
    }

    private void loadLocalSettings() {
        String serverId = getConfig().getString("server-id", "paper-lobby");
        String proxyUrl = getConfig().getString("proxy-url", "http://127.0.0.1:25765");
        String token = getConfig().getString("token", "change-me");
        Duration timeout = Duration.ofMillis(Math.max(500L, getConfig().getLong("request-timeout-millis", 3000L)));

        this.httpClient = new StatsHttpClient(URI.create(proxyUrl), token);
        this.reporter = new StatsReporter(serverId, httpClient, timeout);
        this.movementSettings = new MovementSettings(
                getConfig().getBoolean("movement.enabled", true),
                getConfig().getBoolean("movement.count-spectator", false),
                getConfig().getBoolean("movement.count-vehicles", false),
                Math.max(1.0D, getConfig().getDouble("movement.max-distance-per-event", 32.0D))
        );
        this.hologramWall = HologramWall.fromConfig(this, httpClient, timeout);
    }

    private void add(Player player, StatMetric metric, long delta) {
        if (reporter != null) {
            reporter.add(player.getUniqueId(), player.getName(), metric, delta);
        }
    }

    private void flushStats() {
        if (reporter == null) {
            return;
        }
        StatsReporter.FlushResult result = reporter.flushOnce();
        if (result.attempted() && !result.success()) {
            long now = System.currentTimeMillis();
            if (now - lastFlushWarningMillis > 30_000L) {
                lastFlushWarningMillis = now;
                getLogger().warning("Could not send stats to Velocity: " + result.errorMessage());
            }
        } else if (result.attempted() && result.success() && vanillaImportMarkerToWrite != null) {
            markVanillaImportComplete(vanillaImportMarkerToWrite);
            vanillaImportMarkerToWrite = null;
        }
    }

    private void runVanillaImportIfEnabled() {
        if (!getConfig().getBoolean("vanilla-import.enabled", true)) {
            return;
        }

        Path marker = resolvePluginPath(getConfig().getString("vanilla-import.marker-file", "vanilla-import.done"));
        if (Files.exists(marker)) {
            getLogger().info("Vanilla stats import already completed; marker exists at " + marker);
            return;
        }

        VanillaStatsImporter.ImportResult imported = VanillaStatsImporter.ImportResult.empty();
        for (Path statsDirectory : vanillaStatsDirectories()) {
            try {
                VanillaStatsImporter.ImportResult result = VanillaStatsImporter.importDirectory(
                        statsDirectory,
                        reporter,
                        this::resolveOfflineName,
                        this::isBlockStatistic
                );
                imported = imported.plus(result);
                if (!result.isEmpty()) {
                    getLogger().info("Queued vanilla stats from " + statsDirectory + " for " + result.players()
                            + " players; skipped=" + result.skippedPlayers());
                }
            } catch (IOException e) {
                getLogger().warning("Could not import vanilla stats from " + statsDirectory + ": " + e.getMessage());
            }
        }

        if (imported.isEmpty()) {
            getLogger().info("No vanilla stats were imported; skipped=" + imported.skippedPlayers());
            markVanillaImportComplete(marker);
            return;
        }

        getLogger().info("Queued vanilla stats import: players=" + imported.players()
                + ", skipped=" + imported.skippedPlayers()
                + ", broken=" + imported.blocksBroken()
                + ", placed=" + imported.blocksPlaced()
                + ", move_cm=" + imported.moveCentimeters()
                + ", deaths=" + imported.deaths()
                + ", online_seconds=" + imported.onlineSeconds());
        vanillaImportMarkerToWrite = marker;
        flushStats();
    }

    private List<Path> vanillaStatsDirectories() {
        Set<Path> directories = new LinkedHashSet<>();
        List<String> configured = getConfig().getStringList("vanilla-import.stats-directories");
        if (!configured.isEmpty()) {
            for (String value : configured) {
                if (value != null && !value.isBlank()) {
                    directories.add(resolveWorldPath(value).normalize());
                }
            }
            return new ArrayList<>(directories);
        }

        for (World world : Bukkit.getWorlds()) {
            directories.add(world.getWorldFolder().toPath().resolve("stats").normalize());
        }
        return new ArrayList<>(directories);
    }

    private Path resolveWorldPath(String value) {
        Path path = Path.of(value);
        if (path.isAbsolute()) {
            return path;
        }
        return getServer().getWorldContainer().toPath().resolve(path);
    }

    private Path resolvePluginPath(String value) {
        Path path = Path.of(value);
        if (path.isAbsolute()) {
            return path;
        }
        return getDataFolder().toPath().resolve(path);
    }

    private String resolveOfflineName(UUID playerId) {
        String cached = usercacheNames.get(playerId);
        if (cached != null && !cached.isBlank()) {
            return cached;
        }
        OfflinePlayer player = Bukkit.getOfflinePlayer(playerId);
        String name = player.getName();
        return name == null || name.isBlank() ? playerId.toString() : name;
    }

    private int syncUsercacheNames() {
        Path usercache = getServer().getWorldContainer().toPath().resolve("usercache.json");
        try {
            usercacheNames = UsercacheNames.load(usercache);
        } catch (IOException e) {
            getLogger().warning("Could not read usercache names from " + usercache + ": " + e.getMessage());
            usercacheNames = Map.of();
            return 0;
        }
        for (Map.Entry<UUID, String> entry : usercacheNames.entrySet()) {
            reporter.updateName(entry.getKey(), entry.getValue());
        }
        if (!usercacheNames.isEmpty()) {
            getLogger().info("Queued " + usercacheNames.size() + " usercache name updates for Velocity.");
        }
        return usercacheNames.size();
    }

    private boolean isBlockStatistic(String identifier) {
        String key = identifier.contains(":") ? identifier.substring(identifier.indexOf(':') + 1) : identifier;
        Material material = Material.matchMaterial(key.toUpperCase(Locale.ROOT), false);
        return material != null && material.isBlock();
    }

    private void markVanillaImportComplete(Path marker) {
        try {
            Files.createDirectories(marker.getParent());
            Files.writeString(marker, "Vanilla stats imported.\n");
            getLogger().info("Vanilla stats import marker written: " + marker);
        } catch (IOException e) {
            getLogger().warning("Could not write vanilla stats import marker " + marker + ": " + e.getMessage());
        }
    }

    private record MovementSettings(boolean enabled, boolean countSpectator, boolean countVehicles, double maxDistancePerEvent) {
    }

    private static final class HologramWall {
        private final GlobalStatsPaperPlugin plugin;
        private final StatsHttpClient httpClient;
        private final Duration timeout;
        private final boolean enabled;
        private final String worldName;
        private final double x;
        private final double y;
        private final double z;
        private final Facing facing;
        private final double columnSpacing;
        private final int rotationSeconds;
        private final int lineWidth;
        private final String markerTag;
        private final List<UUID> columns = new ArrayList<>();

        private volatile StatsSnapshot snapshot = StatsSnapshot.empty();
        private int frameIndex;
        private int secondsOnFrame;
        private boolean warnedMissingWorld;

        private HologramWall(
                GlobalStatsPaperPlugin plugin,
                StatsHttpClient httpClient,
                Duration timeout,
                boolean enabled,
                String worldName,
                double x,
                double y,
                double z,
                Facing facing,
                double columnSpacing,
                int rotationSeconds,
                int lineWidth,
                String markerTag
        ) {
            this.plugin = plugin;
            this.httpClient = httpClient;
            this.timeout = timeout;
            this.enabled = enabled;
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.facing = facing;
            this.columnSpacing = columnSpacing;
            this.rotationSeconds = rotationSeconds;
            this.lineWidth = lineWidth;
            this.markerTag = markerTag;
        }

        static HologramWall fromConfig(GlobalStatsPaperPlugin plugin, StatsHttpClient httpClient, Duration timeout) {
            return new HologramWall(
                    plugin,
                    httpClient,
                    timeout,
                    plugin.getConfig().getBoolean("hologram.enabled", true),
                    plugin.getConfig().getString("hologram.world", "world"),
                    plugin.getConfig().getDouble("hologram.x", 0.5D),
                    plugin.getConfig().getDouble("hologram.y", 80.0D),
                    plugin.getConfig().getDouble("hologram.z", 0.5D),
                    Facing.fromConfig(plugin.getConfig().getString("hologram.facing", "south")),
                    Math.max(0.5D, plugin.getConfig().getDouble("hologram.column-spacing", 2.4D)),
                    Math.max(2, plugin.getConfig().getInt("hologram.rotation-seconds", 8)),
                    Math.max(40, plugin.getConfig().getInt("hologram.line-width", 220)),
                    plugin.getConfig().getString("hologram.marker-tag", "global_stats_wall")
            );
        }

        boolean enabled() {
            return enabled;
        }

        void fetchSnapshot() {
            try {
                snapshot = httpClient.fetchSnapshot(timeout);
            } catch (Exception e) {
                plugin.getLogger().fine("Could not refresh stats hologram snapshot: " + e.getMessage());
            }
        }

        void tick() {
            if (!enabled) {
                return;
            }
            if (!ensureColumns()) {
                return;
            }
            secondsOnFrame++;
            if (secondsOnFrame >= rotationSeconds) {
                secondsOnFrame = 0;
                frameIndex = (frameIndex + 1) % StatMetric.values().length;
            }
            renderTable();
        }

        void remove() {
            for (World world : Bukkit.getWorlds()) {
                for (TextDisplay display : world.getEntitiesByClass(TextDisplay.class)) {
                    if (display.getScoreboardTags().contains(markerTag)) {
                        display.remove();
                    }
                }
            }
            columns.clear();
        }

        private boolean ensureColumns() {
            World world = Bukkit.getWorld(worldName);
            if (world == null) {
                if (!warnedMissingWorld) {
                    warnedMissingWorld = true;
                    plugin.getLogger().warning("Hologram world does not exist: " + worldName);
                }
                return false;
            }

            columns.removeIf(id -> {
                org.bukkit.entity.Entity entity = Bukkit.getEntity(id);
                return !(entity instanceof TextDisplay) || entity.isDead();
            });
            if (columns.size() == 4) {
                return true;
            }

            remove();
            Vector right = facing.rightVector();
            double[] offsets = {
                    -columnSpacing * 1.8D,
                    -columnSpacing * 0.45D,
                    columnSpacing * 0.35D,
                    columnSpacing * 1.65D
            };
            for (int i = 0; i < 4; i++) {
                double offset = offsets[i];
                Location location = new Location(
                        world,
                        x + right.getX() * offset,
                        y,
                        z + right.getZ() * offset,
                        facing.yaw(),
                        0.0F
                );
                int column = i;
                TextDisplay display = world.spawn(location, TextDisplay.class, entity -> {
                    entity.addScoreboardTag(markerTag);
                    entity.setPersistent(false);
                    entity.setInvulnerable(true);
                    entity.setBillboard(Display.Billboard.FIXED);
                    entity.setAlignment(TextDisplay.TextAlignment.CENTER);
                    entity.setLineWidth(column == 1 ? 70 : lineWidth);
                    entity.setShadowed(true);
                    entity.setDefaultBackground(false);
                    entity.setBackgroundColor(Color.fromARGB(70, 0, 0, 0));
                    entity.setTextOpacity((byte) 255);
                    entity.setText(color("&7加载中..."));
                });
                columns.add(display.getUniqueId());
            }
            return true;
        }

        private void renderTable() {
            StatMetric metric = StatMetric.values()[frameIndex];
            String[] texts = new String[4];
            texts[0] = "&6&l" + metric.displayName()
                    + "\n&7\u5168\u670d\u603b\u6570"
                    + "\n&e" + metric.format(snapshot.total(metric));

            List<TopEntry> top = snapshot.topFor(metric);
            StringBuilder ranks = new StringBuilder("&6&l\u4f4d\u6b21\n&7-");
            StringBuilder names = new StringBuilder("&6&l\u540d\u79f0\n&b\u771f\u4eba &f\u5047\u4eba");
            StringBuilder values = new StringBuilder("&6&l\u6570\u91cf\n&7-");
            for (int i = 0; i < 10; i++) {
                if (i < top.size()) {
                    TopEntry entry = top.get(i);
                    ranks.append("\n&e#").append(entry.rank());
                    names.append('\n').append(entry.realPlayer() ? "&b" : "&f").append(displayName(entry.playerName()));
                    values.append("\n&a").append(metric.format(entry.value()));
                } else {
                    ranks.append("\n&8#").append(i + 1);
                    names.append("\n&7-");
                    values.append("\n&8-");
                }
            }
            texts[1] = ranks.toString();
            texts[2] = names.toString();
            texts[3] = values.toString();

            for (int i = 0; i < columns.size() && i < texts.length; i++) {
                org.bukkit.entity.Entity entity = Bukkit.getEntity(columns.get(i));
                if (entity instanceof TextDisplay display) {
                    display.setText(color(texts[i]));
                }
            }
        }

        private static String color(String text) {
            return ChatColor.translateAlternateColorCodes('&', text);
        }

        private static String displayName(String value) {
            if (value == null || value.isBlank()) {
                return "-";
            }
            String trimmed = value.trim();
            if (trimmed.matches("[0-9a-fA-F\\-]{32,36}")) {
                return trimmed.substring(0, Math.min(8, trimmed.length()));
            }
            return trimmed.length() <= 14 ? trimmed : trimmed.substring(0, 13) + ".";
        }
    }

    private enum Facing {
        NORTH(180.0F, new Vector(1.0D, 0.0D, 0.0D)),
        SOUTH(0.0F, new Vector(1.0D, 0.0D, 0.0D)),
        EAST(-90.0F, new Vector(0.0D, 0.0D, 1.0D)),
        WEST(90.0F, new Vector(0.0D, 0.0D, 1.0D));

        private final float yaw;
        private final Vector rightVector;

        Facing(float yaw, Vector rightVector) {
            this.yaw = yaw;
            this.rightVector = rightVector;
        }

        float yaw() {
            return yaw;
        }

        Vector rightVector() {
            return rightVector.clone();
        }

        static Facing fromConfig(String value) {
            try {
                return Facing.valueOf(value.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return SOUTH;
            }
        }
    }
}
