package com.codex.globalstats.common;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class StatsHttpClient {
    private final URI baseUri;
    private final String token;
    private final HttpClient client;

    public StatsHttpClient(URI baseUri, String token) {
        this.baseUri = baseUri;
        this.token = token == null ? "" : token;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5L))
                .build();
    }

    public boolean postBatch(StatsBatch batch, Duration timeout) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(resolve("/v1/ingest"))
                .timeout(timeout)
                .header("Content-Type", StatsWire.CONTENT_TYPE)
                .POST(HttpRequest.BodyPublishers.ofString(StatsWire.encodeBatch(batch)));
        applyAuth(request);
        HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        return response.statusCode() >= 200 && response.statusCode() < 300;
    }

    public StatsSnapshot fetchSnapshot(Duration timeout) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(resolve("/v1/snapshot"))
                .timeout(timeout)
                .GET();
        applyAuth(request);
        HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("Snapshot request returned HTTP " + response.statusCode());
        }
        return StatsWire.decodeSnapshot(response.body());
    }

    public Set<UUID> fetchKnownPlayers(Duration timeout) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(resolve("/v1/known-players"))
                .timeout(timeout)
                .GET();
        applyAuth(request);
        HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("Known players request returned HTTP " + response.statusCode());
        }

        Set<UUID> players = new HashSet<>();
        String[] lines = response.body() == null ? new String[0] : response.body().split("\\R");
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\\t", -1);
            try {
                players.add(UUID.fromString(parts[0]));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return Set.copyOf(players);
    }

    private URI resolve(String path) {
        String base = baseUri.toString();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return URI.create(base + path);
    }

    private void applyAuth(HttpRequest.Builder request) {
        if (!token.isBlank()) {
            request.header("Authorization", "Bearer " + token);
            request.header("X-Global-Stats-Token", token);
        }
    }
}
