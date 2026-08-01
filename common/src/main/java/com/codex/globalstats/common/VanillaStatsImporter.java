package com.codex.globalstats.common;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class VanillaStatsImporter {
    private static final Pattern NUMERIC_ENTRY = Pattern.compile("\"((?:\\\\.|[^\"])*)\"\\s*:\\s*(-?\\d+)");

    private VanillaStatsImporter() {
    }

    public static ImportResult importDirectory(
            Path statsDirectory,
            StatsReporter reporter,
            Function<UUID, String> nameResolver,
            Predicate<String> placedBlockPredicate
    ) throws IOException {
        return importDirectory(statsDirectory, reporter, nameResolver, ignored -> true, placedBlockPredicate);
    }

    public static ImportResult importDirectory(
            Path statsDirectory,
            StatsReporter reporter,
            Function<UUID, String> nameResolver,
            Predicate<UUID> playerPredicate,
            Predicate<String> placedBlockPredicate
    ) throws IOException {
        if (!Files.isDirectory(statsDirectory)) {
            return ImportResult.empty();
        }

        ImportResult total = ImportResult.empty();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(statsDirectory, "*.json")) {
            for (Path file : files) {
                UUID playerId = uuidFromFileName(file);
                if (playerId == null) {
                    continue;
                }
                if (!playerPredicate.test(playerId)) {
                    total = total.skippedPlayer();
                    continue;
                }

                PlayerTotals playerTotals = parse(Files.readString(file, StandardCharsets.UTF_8), placedBlockPredicate);
                if (playerTotals.isEmpty()) {
                    continue;
                }

                String playerName = resolveName(playerId, nameResolver);
                reporter.add(playerId, playerName, StatMetric.BLOCKS_BROKEN, playerTotals.blocksBroken());
                reporter.add(playerId, playerName, StatMetric.BLOCKS_PLACED, playerTotals.blocksPlaced());
                reporter.add(playerId, playerName, StatMetric.MOVE_CM, playerTotals.moveCentimeters());
                reporter.add(playerId, playerName, StatMetric.DEATHS, playerTotals.deaths());
                reporter.add(playerId, playerName, StatMetric.ONLINE_SECONDS, playerTotals.onlineSeconds());
                total = total.plus(playerTotals);
            }
        }
        return total;
    }

    private static PlayerTotals parse(String json, Predicate<String> placedBlockPredicate) {
        long broken = sumAll(extractObject(json, "minecraft:mined"));
        long placed = sumMatching(extractObject(json, "minecraft:used"), placedBlockPredicate);
        String custom = extractObject(json, "minecraft:custom");
        long moved = sumMovement(custom);
        long deaths = valueOf(custom, "minecraft:deaths");
        long onlineSeconds = valueOf(custom, "minecraft:play_time") / 20L;
        return new PlayerTotals(1, broken, placed, moved, deaths, onlineSeconds);
    }

    private static long sumAll(String object) {
        return sumMatching(object, ignored -> true);
    }

    private static long sumMatching(String object, Predicate<String> predicate) {
        if (object == null || object.isBlank()) {
            return 0L;
        }
        long total = 0L;
        Matcher matcher = NUMERIC_ENTRY.matcher(object);
        while (matcher.find()) {
            String key = unescape(matcher.group(1));
            long value = parseLong(matcher.group(2));
            if (value > 0L && predicate.test(key)) {
                total += value;
            }
        }
        return total;
    }

    private static long sumMovement(String object) {
        if (object == null || object.isBlank()) {
            return 0L;
        }
        long total = 0L;
        Matcher matcher = NUMERIC_ENTRY.matcher(object);
        while (matcher.find()) {
            String key = unescape(matcher.group(1));
            long value = parseLong(matcher.group(2));
            if (value > 0L && key.startsWith("minecraft:") && key.endsWith("_one_cm")) {
                total += value;
            }
        }
        return total;
    }

    private static long valueOf(String object, String key) {
        if (object == null || object.isBlank()) {
            return 0L;
        }
        Matcher matcher = NUMERIC_ENTRY.matcher(object);
        while (matcher.find()) {
            if (key.equals(unescape(matcher.group(1)))) {
                return parseLong(matcher.group(2));
            }
        }
        return 0L;
    }

    private static String extractObject(String json, String key) {
        int keyIndex = json.indexOf('"' + key + '"');
        if (keyIndex < 0) {
            return null;
        }
        int colon = json.indexOf(':', keyIndex + key.length() + 2);
        if (colon < 0) {
            return null;
        }
        int start = json.indexOf('{', colon + 1);
        if (start < 0) {
            return null;
        }

        boolean inString = false;
        boolean escaped = false;
        int depth = 0;
        for (int i = start; i < json.length(); i++) {
            char ch = json.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (ch == '\\' && inString) {
                escaped = true;
                continue;
            }
            if (ch == '"') {
                inString = !inString;
                continue;
            }
            if (inString) {
                continue;
            }
            if (ch == '{') {
                depth++;
            } else if (ch == '}') {
                depth--;
                if (depth == 0) {
                    return json.substring(start + 1, i);
                }
            }
        }
        return null;
    }

    private static UUID uuidFromFileName(Path file) {
        String name = file.getFileName().toString();
        if (!name.endsWith(".json")) {
            return null;
        }
        try {
            return UUID.fromString(name.substring(0, name.length() - ".json".length()));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String resolveName(UUID playerId, Function<UUID, String> nameResolver) {
        try {
            String resolved = nameResolver.apply(playerId);
            if (resolved != null && !resolved.isBlank()) {
                return resolved;
            }
        } catch (RuntimeException ignored) {
        }
        return playerId.toString();
    }

    private static String unescape(String value) {
        return value.replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static long parseLong(String value) {
        try {
            return Math.max(0L, Long.parseLong(value));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private record PlayerTotals(int players, long blocksBroken, long blocksPlaced, long moveCentimeters, long deaths, long onlineSeconds) {
        boolean isEmpty() {
            return blocksBroken <= 0L && blocksPlaced <= 0L && moveCentimeters <= 0L && deaths <= 0L && onlineSeconds <= 0L;
        }
    }

    public record ImportResult(int players, int skippedPlayers, long blocksBroken, long blocksPlaced, long moveCentimeters, long deaths, long onlineSeconds) {
        public static ImportResult empty() {
            return new ImportResult(0, 0, 0L, 0L, 0L, 0L, 0L);
        }

        private ImportResult plus(PlayerTotals totals) {
            return new ImportResult(
                    players + totals.players(),
                    skippedPlayers,
                    blocksBroken + totals.blocksBroken(),
                    blocksPlaced + totals.blocksPlaced(),
                    moveCentimeters + totals.moveCentimeters(),
                    deaths + totals.deaths(),
                    onlineSeconds + totals.onlineSeconds()
            );
        }

        private ImportResult skippedPlayer() {
            return new ImportResult(players, skippedPlayers + 1, blocksBroken, blocksPlaced, moveCentimeters, deaths, onlineSeconds);
        }

        public ImportResult plus(ImportResult other) {
            return new ImportResult(
                    players + other.players(),
                    skippedPlayers + other.skippedPlayers(),
                    blocksBroken + other.blocksBroken(),
                    blocksPlaced + other.blocksPlaced(),
                    moveCentimeters + other.moveCentimeters(),
                    deaths + other.deaths(),
                    onlineSeconds + other.onlineSeconds()
            );
        }

        public boolean isEmpty() {
            return players <= 0;
        }
    }
}
