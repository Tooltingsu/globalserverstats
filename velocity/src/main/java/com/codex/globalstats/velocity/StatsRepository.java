package com.codex.globalstats.velocity;

import com.codex.globalstats.common.StatMetric;
import com.codex.globalstats.common.StatsBatch;
import com.codex.globalstats.common.StatsDelta;
import com.codex.globalstats.common.StatsSnapshot;
import com.codex.globalstats.common.StatsWire;
import com.codex.globalstats.common.TopEntry;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class StatsRepository {
    private static final ZonedDateTime SERVER_OPEN_TIME = LocalDateTime.of(2025, 12, 10, 10, 0, 0)
            .atZone(ZoneId.systemDefault());

    private final Path playersFile;
    private final Path knownPlayersFile;
    private final Path processedBatchesFile;
    private final int maxProcessedBatches;
    private final Map<UUID, StoredPlayerStats> players = new ConcurrentHashMap<>();
    private final Map<UUID, String> knownPlayers = new ConcurrentHashMap<>();
    private final LinkedHashSet<String> processedBatches = new LinkedHashSet<>();

    StatsRepository(Path dataDirectory, int maxProcessedBatches) throws IOException {
        Files.createDirectories(dataDirectory);
        this.playersFile = dataDirectory.resolve("players.tsv");
        this.knownPlayersFile = dataDirectory.resolve("real_players.tsv");
        this.processedBatchesFile = dataDirectory.resolve("processed_batches.txt");
        this.maxProcessedBatches = Math.max(100, maxProcessedBatches);
        load();
    }

    synchronized boolean applyBatch(StatsBatch batch) throws IOException {
        if (processedBatches.contains(batch.batchId())) {
            return false;
        }
        for (StatsDelta delta : batch.deltas()) {
            players.computeIfAbsent(delta.playerId(), ignored ->
                    new StoredPlayerStats(delta.playerId(), delta.playerName(), 0L, 0L, 0L, 0L, 0L)
            ).add(delta);
        }
        rememberBatch(batch.batchId());
        saveAll();
        return true;
    }

    synchronized StatsSnapshot snapshot() {
        long broken = 0L;
        long placed = 0L;
        long move = 0L;
        long deaths = 0L;
        List<StoredPlayerStats> allPlayers = new ArrayList<>(players.values());
        for (StoredPlayerStats stats : allPlayers) {
            broken += stats.blocksBroken();
            placed += stats.blocksPlaced();
            move += stats.moveCentimeters();
            deaths += stats.deaths();
        }

        EnumMap<StatMetric, List<TopEntry>> top = new EnumMap<>(StatMetric.class);
        for (StatMetric metric : StatMetric.values()) {
            top.put(metric, top(metric, 10));
        }
        return new StatsSnapshot(broken, placed, move, deaths, serverRuntimeSeconds(), top);
    }

    synchronized void recordKnownPlayer(UUID playerId, String playerName) {
        if (playerId == null) {
            return;
        }
        String current = knownPlayers.get(playerId);
        if (shouldUseKnownName(playerName, current)) {
            knownPlayers.put(playerId, playerName);
        } else if (current == null) {
            knownPlayers.put(playerId, playerId.toString());
        }
    }

    synchronized Map<UUID, String> knownPlayers() {
        return Map.copyOf(knownPlayers);
    }

    synchronized Optional<StoredPlayerStats> get(UUID playerId) {
        return Optional.ofNullable(players.get(playerId));
    }

    synchronized Optional<StoredPlayerStats> findByName(String playerName) {
        String normalized = playerName.toLowerCase(Locale.ROOT);
        return players.values().stream()
                .filter(stats -> stats.playerName().toLowerCase(Locale.ROOT).equals(normalized))
                .findFirst();
    }

    synchronized List<TopEntry> top(StatMetric metric, int limit) {
        List<StoredPlayerStats> sorted = players.values().stream()
                .filter(stats -> stats.value(metric) > 0L)
                .sorted(Comparator.comparingLong((StoredPlayerStats stats) -> stats.value(metric)).reversed())
                .limit(limit)
                .toList();
        List<TopEntry> entries = new ArrayList<>();
        int rank = 1;
        for (StoredPlayerStats stats : sorted) {
            entries.add(new TopEntry(rank, stats.playerId(), stats.playerName(), stats.value(metric), knownPlayers.containsKey(stats.playerId())));
            rank++;
        }
        return entries;
    }

    synchronized void saveAll() throws IOException {
        StringBuilder playersContent = new StringBuilder();
        for (StoredPlayerStats stats : players.values()) {
            playersContent.append(stats.playerId())
                    .append('\t')
                    .append(StatsWire.escape(stats.playerName()))
                    .append('\t')
                    .append(stats.blocksBroken())
                    .append('\t')
                    .append(stats.blocksPlaced())
                    .append('\t')
                    .append(stats.moveCentimeters())
                    .append('\t')
                    .append(stats.deaths())
                    .append('\t')
                    .append(stats.onlineSeconds())
                    .append('\n');
        }
        writeAtomically(playersFile, playersContent.toString());

        StringBuilder knownPlayersContent = new StringBuilder();
        knownPlayers.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> knownPlayersContent.append(entry.getKey())
                        .append('\t')
                        .append(StatsWire.escape(entry.getValue()))
                        .append('\n'));
        writeAtomically(knownPlayersFile, knownPlayersContent.toString());

        StringBuilder batchesContent = new StringBuilder();
        for (String batchId : processedBatches) {
            batchesContent.append(batchId).append('\n');
        }
        writeAtomically(processedBatchesFile, batchesContent.toString());
    }

    private void load() throws IOException {
        if (Files.isRegularFile(playersFile)) {
            for (String line : Files.readAllLines(playersFile)) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split("\\t", -1);
                if (parts.length < 5) {
                    continue;
                }
                UUID playerId = UUID.fromString(parts[0]);
                players.put(playerId, new StoredPlayerStats(
                        playerId,
                        StatsWire.unescape(parts[1]),
                        parseLong(parts[2]),
                        parseLong(parts[3]),
                        parseLong(parts[4]),
                        parseOptionalLong(parts, 5),
                        parseOptionalLong(parts, 6)
                ));
            }
        }

        if (Files.isRegularFile(knownPlayersFile)) {
            for (String line : Files.readAllLines(knownPlayersFile)) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split("\\t", -1);
                if (parts.length < 1) {
                    continue;
                }
                UUID playerId = UUID.fromString(parts[0]);
                String playerName = parts.length >= 2 ? StatsWire.unescape(parts[1]) : playerId.toString();
                knownPlayers.put(playerId, playerName);
            }
        }

        if (Files.isRegularFile(processedBatchesFile)) {
            for (String line : Files.readAllLines(processedBatchesFile)) {
                if (!line.isBlank()) {
                    rememberBatch(line.trim());
                }
            }
        }
    }

    private void rememberBatch(String batchId) {
        processedBatches.add(batchId);
        while (processedBatches.size() > maxProcessedBatches) {
            String oldest = processedBatches.iterator().next();
            processedBatches.remove(oldest);
        }
    }

    private static long parseLong(String value) {
        try {
            return Math.max(0L, Long.parseLong(value));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static long parseOptionalLong(String[] parts, int index) {
        if (index >= parts.length) {
            return 0L;
        }
        return parseLong(parts[index]);
    }

    private static long serverRuntimeSeconds() {
        long seconds = Duration.between(SERVER_OPEN_TIME, ZonedDateTime.now()).getSeconds();
        return Math.max(0L, seconds);
    }

    private static boolean shouldUseKnownName(String latestName, String currentName) {
        if (latestName == null || latestName.isBlank()) {
            return false;
        }
        if (!isUuidString(latestName)) {
            return true;
        }
        return currentName == null || currentName.isBlank() || isUuidString(currentName);
    }

    private static boolean isUuidString(String value) {
        return value != null && value.matches("[0-9a-fA-F\\-]{32,36}");
    }

    private static void writeAtomically(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, content);
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
