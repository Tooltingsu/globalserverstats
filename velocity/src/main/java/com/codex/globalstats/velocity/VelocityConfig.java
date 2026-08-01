package com.codex.globalstats.velocity;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

record VelocityConfig(
        String bindHost,
        int port,
        String token,
        int saveIntervalSeconds,
        int maxProcessedBatches
) {
    static VelocityConfig load(Path file) throws IOException {
        Properties defaults = defaults();
        if (!Files.exists(file)) {
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(file)) {
                defaults.store(out, "GlobalServerStats Velocity config");
            }
        }

        Properties properties = new Properties(defaults);
        try (InputStream in = Files.newInputStream(file)) {
            properties.load(in);
        }

        return new VelocityConfig(
                properties.getProperty("bind-host", "0.0.0.0"),
                parseInt(properties.getProperty("port"), 25765),
                properties.getProperty("token", "change-me"),
                parseInt(properties.getProperty("save-interval-seconds"), 60),
                parseInt(properties.getProperty("max-processed-batches"), 5000)
        );
    }

    private static Properties defaults() {
        Properties properties = new Properties();
        properties.setProperty("bind-host", "0.0.0.0");
        properties.setProperty("port", "25765");
        properties.setProperty("token", "change-me");
        properties.setProperty("save-interval-seconds", "60");
        properties.setProperty("max-processed-batches", "5000");
        return properties;
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
