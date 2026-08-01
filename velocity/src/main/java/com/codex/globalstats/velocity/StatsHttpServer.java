package com.codex.globalstats.velocity;

import com.codex.globalstats.common.StatsBatch;
import com.codex.globalstats.common.StatsWire;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class StatsHttpServer {
    private final VelocityConfig config;
    private final StatsRepository repository;
    private final Logger logger;
    private final ExecutorService executor;
    private final HttpServer server;

    StatsHttpServer(VelocityConfig config, StatsRepository repository, Logger logger) throws IOException {
        this.config = config;
        this.repository = repository;
        this.logger = logger;
        this.executor = Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "GlobalServerStats-HTTP");
            thread.setDaemon(true);
            return thread;
        });
        this.server = HttpServer.create(new InetSocketAddress(config.bindHost(), config.port()), 32);
        server.createContext("/v1/ingest", this::handleIngest);
        server.createContext("/v1/snapshot", this::handleSnapshot);
        server.createContext("/v1/known-players", this::handleKnownPlayers);
        server.createContext("/v1/health", this::handleHealth);
        server.setExecutor(executor);
    }

    void start() {
        server.start();
    }

    void stop() {
        server.stop(1);
        executor.shutdownNow();
    }

    private void handleIngest(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            send(exchange, 405, "method not allowed");
            return;
        }
        if (!authorized(exchange)) {
            send(exchange, 401, "unauthorized");
            return;
        }

        try {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            StatsBatch batch = StatsWire.decodeBatch(body);
            boolean applied = repository.applyBatch(batch);
            send(exchange, 200, applied ? "ok" : "ok duplicate");
        } catch (Exception e) {
            logger.warn("Rejected stats batch: {}", e.getMessage());
            send(exchange, 400, "bad request: " + e.getMessage());
        }
    }

    private void handleSnapshot(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            send(exchange, 405, "method not allowed");
            return;
        }
        if (!authorized(exchange)) {
            send(exchange, 401, "unauthorized");
            return;
        }
        send(exchange, 200, StatsWire.encodeSnapshot(repository.snapshot()));
    }

    private void handleKnownPlayers(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            send(exchange, 405, "method not allowed");
            return;
        }
        if (!authorized(exchange)) {
            send(exchange, 401, "unauthorized");
            return;
        }

        StringBuilder builder = new StringBuilder();
        repository.knownPlayers().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> builder.append(entry.getKey())
                        .append('\t')
                        .append(StatsWire.escape(entry.getValue()))
                        .append('\n'));
        send(exchange, 200, builder.toString());
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        send(exchange, 200, "ok");
    }

    private boolean authorized(HttpExchange exchange) {
        String expected = config.token();
        if (expected == null || expected.isBlank()) {
            return true;
        }
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        if (("Bearer " + expected).equals(auth)) {
            return true;
        }
        String header = exchange.getRequestHeaders().getFirst("X-Global-Stats-Token");
        return expected.equals(header);
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", StatsWire.CONTENT_TYPE);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
