package com.codex.globalstats.common;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class StatsReporter {
    private final Object lock = new Object();
    private final String serverId;
    private final StatsHttpClient client;
    private final Duration timeout;
    private final Map<UUID, MutableDelta> pending = new HashMap<>();

    private StatsBatch inFlight;
    private boolean sending;

    public StatsReporter(String serverId, StatsHttpClient client, Duration timeout) {
        this.serverId = serverId;
        this.client = client;
        this.timeout = timeout;
    }

    public void add(UUID playerId, String playerName, StatMetric metric, long delta) {
        if (delta <= 0L) {
            return;
        }
        synchronized (lock) {
            pending.computeIfAbsent(playerId, ignored -> new MutableDelta(playerId, playerName))
                    .add(playerName, metric, delta);
        }
    }

    public void updateName(UUID playerId, String playerName) {
        if (playerId == null || playerName == null || playerName.isBlank() || playerName.equals(playerId.toString())) {
            return;
        }
        synchronized (lock) {
            pending.computeIfAbsent(playerId, ignored -> new MutableDelta(playerId, playerName))
                    .updateName(playerName);
        }
    }

    public FlushResult flushOnce() {
        StatsBatch batch;
        synchronized (lock) {
            if (sending) {
                return new FlushResult(false, false, 0, "A previous send is still running");
            }
            if (inFlight == null) {
                List<StatsDelta> drained = drainPendingLocked();
                if (drained.isEmpty()) {
                    return new FlushResult(false, true, 0, "");
                }
                inFlight = new StatsBatch(UUID.randomUUID().toString(), serverId, drained);
            }
            batch = inFlight;
            sending = true;
        }

        try {
            boolean ok = client.postBatch(batch, timeout);
            if (ok) {
                synchronized (lock) {
                    if (inFlight == batch) {
                        inFlight = null;
                    }
                }
                return new FlushResult(true, true, batch.deltas().size(), "");
            }
            return new FlushResult(true, false, batch.deltas().size(), "HTTP request was not successful");
        } catch (Exception e) {
            return new FlushResult(true, false, batch.deltas().size(), e.getMessage());
        } finally {
            synchronized (lock) {
                sending = false;
            }
        }
    }

    public int pendingPlayers() {
        synchronized (lock) {
            return pending.size() + (inFlight == null ? 0 : inFlight.deltas().size());
        }
    }

    private List<StatsDelta> drainPendingLocked() {
        List<StatsDelta> drained = new ArrayList<>();
        for (MutableDelta delta : pending.values()) {
            StatsDelta snapshot = delta.snapshot();
            if (!snapshot.isEmpty() || snapshot.hasNameUpdate()) {
                drained.add(snapshot);
            }
        }
        pending.clear();
        return drained;
    }

    public record FlushResult(boolean attempted, boolean success, int deltas, String errorMessage) {
    }

    private static final class MutableDelta {
        private final UUID playerId;
        private String playerName;
        private final EnumMap<StatMetric, Long> values = new EnumMap<>(StatMetric.class);

        private MutableDelta(UUID playerId, String playerName) {
            this.playerId = playerId;
            this.playerName = playerName;
        }

        private void add(String latestName, StatMetric metric, long delta) {
            if (latestName != null && !latestName.isBlank()) {
                playerName = latestName;
            }
            values.merge(metric, delta, Long::sum);
        }

        private void updateName(String latestName) {
            if (latestName != null && !latestName.isBlank()) {
                playerName = latestName;
            }
        }

        private StatsDelta snapshot() {
            return new StatsDelta(
                    playerId,
                    playerName,
                    values.getOrDefault(StatMetric.BLOCKS_BROKEN, 0L),
                    values.getOrDefault(StatMetric.BLOCKS_PLACED, 0L),
                    values.getOrDefault(StatMetric.MOVE_CM, 0L),
                    values.getOrDefault(StatMetric.DEATHS, 0L),
                    values.getOrDefault(StatMetric.ONLINE_SECONDS, 0L)
            );
        }
    }
}
