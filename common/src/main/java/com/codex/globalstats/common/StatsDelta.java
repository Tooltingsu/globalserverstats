package com.codex.globalstats.common;

import java.util.Objects;
import java.util.UUID;

public record StatsDelta(
        UUID playerId,
        String playerName,
        long blocksBroken,
        long blocksPlaced,
        long moveCentimeters,
        long deaths,
        long onlineSeconds
) {
    public StatsDelta {
        Objects.requireNonNull(playerId, "playerId");
        playerName = playerName == null || playerName.isBlank() ? playerId.toString() : playerName;
        blocksBroken = Math.max(0L, blocksBroken);
        blocksPlaced = Math.max(0L, blocksPlaced);
        moveCentimeters = Math.max(0L, moveCentimeters);
        deaths = Math.max(0L, deaths);
        onlineSeconds = Math.max(0L, onlineSeconds);
    }

    public boolean isEmpty() {
        return blocksBroken <= 0L && blocksPlaced <= 0L && moveCentimeters <= 0L && deaths <= 0L && onlineSeconds <= 0L;
    }

    public boolean hasNameUpdate() {
        return playerName != null && !playerName.isBlank() && !playerName.equals(playerId.toString());
    }

    public long value(StatMetric metric) {
        return switch (metric) {
            case BLOCKS_BROKEN -> blocksBroken;
            case BLOCKS_PLACED -> blocksPlaced;
            case MOVE_CM -> moveCentimeters;
            case DEATHS -> deaths;
            case ONLINE_SECONDS -> onlineSeconds;
        };
    }
}
