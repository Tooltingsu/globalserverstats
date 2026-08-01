package com.codex.globalstats.common;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.Optional;

public enum StatMetric {
    BLOCKS_BROKEN("blocks_broken", "\u6316\u6398\u6b21\u6570", "\u6b21"),
    BLOCKS_PLACED("blocks_placed", "\u653e\u7f6e\u6b21\u6570", "\u6b21"),
    MOVE_CM("move_cm", "\u79fb\u52a8\u8ddd\u79bb", ""),
    DEATHS("deaths", "\u6b7b\u4ea1\u6b21\u6570", "\u6b21"),
    ONLINE_SECONDS("online_seconds", "\u5728\u7ebf\u65f6\u957f", "");

    private static final NumberFormat INTEGER_FORMAT = NumberFormat.getIntegerInstance(Locale.US);

    private final String key;
    private final String displayName;
    private final String suffix;

    StatMetric(String key, String displayName, String suffix) {
        this.key = key;
        this.displayName = displayName;
        this.suffix = suffix;
    }

    public String key() {
        return key;
    }

    public String displayName() {
        return displayName;
    }

    public String format(long value) {
        return switch (this) {
            case MOVE_CM -> formatDistance(value);
            case ONLINE_SECONDS -> formatDuration(value);
            default -> INTEGER_FORMAT.format(value) + " " + suffix;
        };
    }

    public static Optional<StatMetric> fromKey(String key) {
        for (StatMetric metric : values()) {
            if (metric.key.equalsIgnoreCase(key)) {
                return Optional.of(metric);
            }
        }
        return Optional.empty();
    }

    public static Optional<StatMetric> fromUserInput(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "break", "broken", "mine", "mined", "blocks_broken", "dig" -> Optional.of(BLOCKS_BROKEN);
            case "place", "placed", "blocks_placed" -> Optional.of(BLOCKS_PLACED);
            case "move", "movement", "distance", "walk", "move_cm" -> Optional.of(MOVE_CM);
            case "death", "deaths", "dead", "die" -> Optional.of(DEATHS);
            case "online", "playtime", "time", "online_seconds" -> Optional.of(ONLINE_SECONDS);
            default -> fromKey(value);
        };
    }

    private static String formatDistance(long centimeters) {
        if (centimeters < 100_000L) {
            return String.format(Locale.US, "%.2f m", centimeters / 100.0D);
        }
        return String.format(Locale.US, "%.2f km", centimeters / 100_000.0D);
    }

    private static String formatDuration(long seconds) {
        long safeSeconds = Math.max(0L, seconds);
        long days = safeSeconds / 86_400L;
        long hours = (safeSeconds % 86_400L) / 3_600L;
        long minutes = (safeSeconds % 3_600L) / 60L;
        long remainingSeconds = safeSeconds % 60L;
        return String.format(Locale.US, "%d\u5929 %02d\u65f6%02d\u5206%02d\u79d2", days, hours, minutes, remainingSeconds);
    }
}
