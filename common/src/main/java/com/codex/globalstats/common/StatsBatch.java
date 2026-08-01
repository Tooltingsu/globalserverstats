package com.codex.globalstats.common;

import java.util.List;
import java.util.Objects;

public record StatsBatch(String batchId, String serverId, List<StatsDelta> deltas) {
    public StatsBatch {
        if (batchId == null || batchId.isBlank()) {
            throw new IllegalArgumentException("batchId cannot be blank");
        }
        if (serverId == null || serverId.isBlank()) {
            throw new IllegalArgumentException("serverId cannot be blank");
        }
        Objects.requireNonNull(deltas, "deltas");
        deltas = List.copyOf(deltas);
    }
}
