package com.codex.globalstats.velocity;

import com.codex.globalstats.common.StatMetric;
import com.codex.globalstats.common.StatsDelta;

import java.util.UUID;

final class StoredPlayerStats {
    private final UUID playerId;
    private String playerName;
    private long blocksBroken;
    private long blocksPlaced;
    private long moveCentimeters;
    private long deaths;
    private long onlineSeconds;

    StoredPlayerStats(UUID playerId, String playerName, long blocksBroken, long blocksPlaced, long moveCentimeters, long deaths, long onlineSeconds) {
        this.playerId = playerId;
        this.playerName = playerName;
        this.blocksBroken = blocksBroken;
        this.blocksPlaced = blocksPlaced;
        this.moveCentimeters = moveCentimeters;
        this.deaths = deaths;
        this.onlineSeconds = onlineSeconds;
    }

    UUID playerId() {
        return playerId;
    }

    String playerName() {
        return playerName;
    }

    long blocksBroken() {
        return blocksBroken;
    }

    long blocksPlaced() {
        return blocksPlaced;
    }

    long moveCentimeters() {
        return moveCentimeters;
    }

    long deaths() {
        return deaths;
    }

    long onlineSeconds() {
        return onlineSeconds;
    }

    void add(StatsDelta delta) {
        if (shouldUseName(delta.playerName())) {
            playerName = delta.playerName();
        }
        blocksBroken += delta.blocksBroken();
        blocksPlaced += delta.blocksPlaced();
        moveCentimeters += delta.moveCentimeters();
        deaths += delta.deaths();
        onlineSeconds += delta.onlineSeconds();
    }

    long value(StatMetric metric) {
        return switch (metric) {
            case BLOCKS_BROKEN -> blocksBroken;
            case BLOCKS_PLACED -> blocksPlaced;
            case MOVE_CM -> moveCentimeters;
            case DEATHS -> deaths;
            case ONLINE_SECONDS -> onlineSeconds;
        };
    }

    private boolean shouldUseName(String latestName) {
        if (latestName == null || latestName.isBlank()) {
            return false;
        }
        if (!isUuidString(latestName)) {
            return true;
        }
        return playerName == null || playerName.isBlank() || isUuidString(playerName);
    }

    private static boolean isUuidString(String value) {
        return value != null && value.matches("[0-9a-fA-F\\-]{32,36}");
    }
}
