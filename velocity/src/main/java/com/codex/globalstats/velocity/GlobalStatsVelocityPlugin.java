package com.codex.globalstats.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

@Plugin(
        id = "globalserverstats",
        name = "GlobalServerStats",
        version = "1.0.0",
        description = "Aggregates block and movement stats across Velocity backend servers.",
        authors = {"Codex"}
)
public final class GlobalStatsVelocityPlugin {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private final ProxyServer proxy;
    private final Logger logger;
    private final Path dataDirectory;

    private VelocityConfig config;
    private StatsRepository repository;
    private StatsHttpServer httpServer;

    @Inject
    public GlobalStatsVelocityPlugin(ProxyServer proxy, Logger logger, @DataDirectory Path dataDirectory) {
        this.proxy = proxy;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        try {
            start();
        } catch (Exception e) {
            logger.error("Failed to start GlobalServerStats", e);
            return;
        }

        CommandMeta meta = proxy.getCommandManager()
                .metaBuilder("globalstats")
                .aliases("gstats", "serverstats")
                .plugin(this)
                .build();
        proxy.getCommandManager().register(meta, new GlobalStatsCommand(this));

        proxy.getScheduler()
                .buildTask(this, this::saveQuietly)
                .repeat(Math.max(10, config.saveIntervalSeconds()), TimeUnit.SECONDS)
                .schedule();

        logger.info("GlobalServerStats HTTP endpoint listening on {}:{}", config.bindHost(), config.port());
        if ("change-me".equals(config.token())) {
            logger.warn("GlobalServerStats is using the default token. Change it in {} and in each backend config.", dataDirectory.resolve("config.properties"));
        }
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        if (httpServer != null) {
            httpServer.stop();
        }
        saveQuietly();
    }

    @Subscribe
    public void onPostLogin(PostLoginEvent event) {
        rememberKnownPlayer(event.getPlayer());
        saveQuietly();
    }

    synchronized void reload() throws IOException {
        if (httpServer != null) {
            httpServer.stop();
            httpServer = null;
        }
        config = VelocityConfig.load(dataDirectory.resolve("config.properties"));
        repository = new StatsRepository(dataDirectory, config.maxProcessedBatches());
        rememberCurrentlyOnlinePlayers();
        httpServer = new StatsHttpServer(config, repository, logger);
        httpServer.start();
    }

    StatsRepository repository() {
        return repository;
    }

    ProxyServer proxy() {
        return proxy;
    }

    Component component(String text) {
        return LEGACY.deserialize(text);
    }

    private synchronized void start() throws IOException {
        Files.createDirectories(dataDirectory);
        config = VelocityConfig.load(dataDirectory.resolve("config.properties"));
        repository = new StatsRepository(dataDirectory, config.maxProcessedBatches());
        rememberCurrentlyOnlinePlayers();
        httpServer = new StatsHttpServer(config, repository, logger);
        httpServer.start();
    }

    private void rememberCurrentlyOnlinePlayers() {
        for (Player player : proxy.getAllPlayers()) {
            rememberKnownPlayer(player);
        }
    }

    private void rememberKnownPlayer(Player player) {
        if (repository != null && player != null) {
            repository.recordKnownPlayer(player.getUniqueId(), player.getUsername());
        }
    }

    private void saveQuietly() {
        try {
            if (repository != null) {
                repository.saveAll();
            }
        } catch (IOException e) {
            logger.warn("Could not save GlobalServerStats data", e);
        }
    }
}
