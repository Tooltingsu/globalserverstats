package com.codex.globalstats.common;

import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class StatsWire {
    public static final String CONTENT_TYPE = "text/plain; charset=utf-8";

    private StatsWire() {
    }

    public static String encodeBatch(StatsBatch batch) {
        StringBuilder builder = new StringBuilder();
        builder.append("batch\t")
                .append(escape(batch.batchId()))
                .append('\t')
                .append(escape(batch.serverId()))
                .append('\n');
        for (StatsDelta delta : batch.deltas()) {
            if (delta.isEmpty() && !delta.hasNameUpdate()) {
                continue;
            }
            builder.append("delta\t")
                    .append(delta.playerId())
                    .append('\t')
                    .append(escape(delta.playerName()))
                    .append('\t')
                    .append(delta.blocksBroken())
                    .append('\t')
                    .append(delta.blocksPlaced())
                    .append('\t')
                    .append(delta.moveCentimeters())
                    .append('\t')
                    .append(delta.deaths())
                    .append('\t')
                    .append(delta.onlineSeconds())
                    .append('\n');
        }
        return builder.toString();
    }

    public static StatsBatch decodeBatch(String body) throws IOException {
        String[] lines = body == null ? new String[0] : body.split("\\R");
        String batchId = null;
        String serverId = null;
        List<StatsDelta> deltas = new ArrayList<>();

        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\\t", -1);
            if ("batch".equals(parts[0])) {
                if (parts.length < 3) {
                    throw new IOException("Invalid batch header");
                }
                batchId = unescape(parts[1]);
                serverId = unescape(parts[2]);
            } else if ("delta".equals(parts[0])) {
                if (parts.length < 6) {
                    throw new IOException("Invalid delta line");
                }
                deltas.add(new StatsDelta(
                        UUID.fromString(parts[1]),
                        unescape(parts[2]),
                        parseLong(parts[3]),
                        parseLong(parts[4]),
                        parseLong(parts[5]),
                        parseOptionalLong(parts, 6),
                        parseOptionalLong(parts, 7)
                ));
            }
        }

        if (batchId == null || serverId == null) {
            throw new IOException("Missing batch header");
        }
        return new StatsBatch(batchId, serverId, deltas);
    }

    public static String encodeSnapshot(StatsSnapshot snapshot) {
        StringBuilder builder = new StringBuilder();
        for (StatMetric metric : StatMetric.values()) {
            builder.append("metric\t")
                    .append(metric.key())
                    .append('\t')
                    .append(snapshot.total(metric))
                    .append('\n');
            for (TopEntry entry : snapshot.topFor(metric)) {
                builder.append("top\t")
                        .append(metric.key())
                        .append('\t')
                        .append(entry.rank())
                        .append('\t')
                        .append(entry.playerId())
                        .append('\t')
                        .append(escape(entry.playerName()))
                        .append('\t')
                        .append(entry.value())
                        .append('\t')
                        .append(entry.realPlayer())
                        .append('\n');
            }
        }
        return builder.toString();
    }

    public static StatsSnapshot decodeSnapshot(String body) throws IOException {
        long broken = 0L;
        long placed = 0L;
        long move = 0L;
        long deaths = 0L;
        long onlineSeconds = 0L;
        EnumMap<StatMetric, List<TopEntry>> top = new EnumMap<>(StatMetric.class);

        String[] lines = body == null ? new String[0] : body.split("\\R");
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\\t", -1);
            if ("metric".equals(parts[0])) {
                if (parts.length < 3) {
                    throw new IOException("Invalid metric line");
                }
                StatMetric metric = StatMetric.fromKey(parts[1])
                        .orElseThrow(() -> new IOException("Unknown metric " + parts[1]));
                long value = parseLong(parts[2]);
                switch (metric) {
                    case BLOCKS_BROKEN -> broken = value;
                    case BLOCKS_PLACED -> placed = value;
                    case MOVE_CM -> move = value;
                    case DEATHS -> deaths = value;
                    case ONLINE_SECONDS -> onlineSeconds = value;
                }
            } else if ("top".equals(parts[0])) {
                if (parts.length < 6) {
                    throw new IOException("Invalid top line");
                }
                StatMetric metric = StatMetric.fromKey(parts[1])
                        .orElseThrow(() -> new IOException("Unknown metric " + parts[1]));
                top.computeIfAbsent(metric, ignored -> new ArrayList<>())
                        .add(new TopEntry(
                                (int) parseLong(parts[2]),
                                UUID.fromString(parts[3]),
                                unescape(parts[4]),
                                parseLong(parts[5]),
                                parseOptionalBoolean(parts, 6)
                        ));
            }
        }
        return new StatsSnapshot(broken, placed, move, deaths, onlineSeconds, top);
    }

    public static String escape(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    public static String unescape(String value) {
        return URLDecoder.decode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static long parseLong(String value) throws IOException {
        try {
            return Math.max(0L, Long.parseLong(value));
        } catch (NumberFormatException e) {
            throw new IOException("Invalid number " + value, e);
        }
    }

    private static long parseOptionalLong(String[] parts, int index) throws IOException {
        if (index >= parts.length) {
            return 0L;
        }
        return parseLong(parts[index]);
    }

    private static boolean parseOptionalBoolean(String[] parts, int index) {
        return index < parts.length && Boolean.parseBoolean(parts[index]);
    }
}
