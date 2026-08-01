package com.codex.globalstats.common;

import java.util.UUID;

public record TopEntry(int rank, UUID playerId, String playerName, long value, boolean realPlayer) {
    public TopEntry(int rank, UUID playerId, String playerName, long value) {
        this(rank, playerId, playerName, value, false);
    }
}
