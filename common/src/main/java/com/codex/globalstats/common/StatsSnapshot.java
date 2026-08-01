package com.codex.globalstats.common;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public record StatsSnapshot(
        long blocksBrokenTotal,
        long blocksPlacedTotal,
        long moveCentimetersTotal,
        long deathsTotal,
        long onlineSecondsTotal,
        Map<StatMetric, List<TopEntry>> top
) {
    public StatsSnapshot {
        EnumMap<StatMetric, List<TopEntry>> safeTop = new EnumMap<>(StatMetric.class);
        if (top != null) {
            for (Map.Entry<StatMetric, List<TopEntry>> entry : top.entrySet()) {
                safeTop.put(entry.getKey(), List.copyOf(entry.getValue()));
            }
        }
        for (StatMetric metric : StatMetric.values()) {
            safeTop.putIfAbsent(metric, List.of());
        }
        top = Map.copyOf(safeTop);
    }

    public static StatsSnapshot empty() {
        return new StatsSnapshot(0L, 0L, 0L, 0L, 0L, Map.of());
    }

    public long total(StatMetric metric) {
        return switch (metric) {
            case BLOCKS_BROKEN -> blocksBrokenTotal;
            case BLOCKS_PLACED -> blocksPlacedTotal;
            case MOVE_CM -> moveCentimetersTotal;
            case DEATHS -> deathsTotal;
            case ONLINE_SECONDS -> onlineSecondsTotal;
        };
    }

    public List<TopEntry> topFor(StatMetric metric) {
        return top.getOrDefault(metric, List.of());
    }
}
