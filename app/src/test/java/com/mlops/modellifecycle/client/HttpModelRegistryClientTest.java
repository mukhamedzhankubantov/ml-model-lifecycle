package com.mlops.modellifecycle.client;

import com.mlops.modellifecycle.config.DownstreamConfig;
import com.mlops.modellifecycle.config.DownstreamProperties;
import com.mlops.modellifecycle.domain.DownstreamRejected;
import com.mlops.modellifecycle.domain.DownstreamUnavailable;
import com.mlops.modellifecycle.domain.ModelId;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpModelRegistryClientTest {

    private static HttpModelRegistryClient clientFor(HttpServer server, Duration timeout) {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        RestClient rest = DownstreamConfig.downstream(RestClient.builder(), new DownstreamProperties(base, timeout));
        return new HttpModelRegistryClient(rest);
    }

    private static HttpServer answering(AtomicInteger calls, int status) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/models", ex -> {
            calls.incrementAndGet();
            ex.sendResponseHeaders(status, -1);
            ex.close();
        });
        server.start();
        return server;
    }

    @Test
    void slowAnswerBecomesUnavailableAfterTheClientTimeout() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/models", ex -> {
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            ex.sendResponseHeaders(204, -1);
            ex.close();
        });
        server.start();
        try {
            HttpModelRegistryClient client = clientFor(server, Duration.ofMillis(200));

            long start = System.nanoTime();
            assertThrows(DownstreamUnavailable.class, () -> client.publish(ModelId.newId()));
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;

            assertTrue(elapsedMs < 900, "gave up at the client timeout, took " + elapsedMs + "ms");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void serviceUnavailableIsUnavailableAndPostedOnce() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = answering(calls, 503);
        try {
            HttpModelRegistryClient client = clientFor(server, Duration.ofSeconds(2));

            assertThrows(DownstreamUnavailable.class, () -> client.publish(ModelId.newId()));

            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void tooManyRequestsIsUnavailableAndPostedOnce() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = answering(calls, 429);
        try {
            HttpModelRegistryClient client = clientFor(server, Duration.ofSeconds(2));

            assertThrows(DownstreamUnavailable.class, () -> client.publish(ModelId.newId()));

            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void badRequestIsRejectedAndPostedOnce() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = answering(calls, 400);
        try {
            HttpModelRegistryClient client = clientFor(server, Duration.ofSeconds(2));

            assertThrows(DownstreamRejected.class, () -> client.publish(ModelId.newId()));

            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void connectionRefusedIsUnavailable() throws IOException {
        HttpServer server = answering(new AtomicInteger(), 204);
        HttpModelRegistryClient client = clientFor(server, Duration.ofSeconds(2));
        server.stop(0);

        assertThrows(DownstreamUnavailable.class, () -> client.publish(ModelId.newId()));
    }

    @Test
    void successIsSilentAndSendsTheCorrelationHeader() throws IOException {
        AtomicReference<String> header = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/models", ex -> {
            header.set(ex.getRequestHeaders().getFirst("X-Correlation-Id"));
            ex.sendResponseHeaders(204, -1);
            ex.close();
        });
        server.start();
        MDC.put("correlationId", "mlops-4421");
        try {
            HttpModelRegistryClient client = clientFor(server, Duration.ofSeconds(2));

            assertDoesNotThrow(() -> client.publish(ModelId.newId()));

            assertEquals("mlops-4421", header.get());
        } finally {
            MDC.clear();
            server.stop(0);
        }
    }

    @Test
    void mapSplitsTryLaterFromBadRequest() {
        assertEquals(DownstreamUnavailable.class, HttpModelRegistryClient.map(429).getClass());
        assertEquals(DownstreamUnavailable.class, HttpModelRegistryClient.map(500).getClass());
        assertEquals(DownstreamUnavailable.class, HttpModelRegistryClient.map(504).getClass());
        assertEquals(DownstreamRejected.class, HttpModelRegistryClient.map(400).getClass());
        assertEquals(DownstreamRejected.class, HttpModelRegistryClient.map(401).getClass());
        assertEquals(DownstreamRejected.class, HttpModelRegistryClient.map(404).getClass());
        assertEquals(DownstreamRejected.class, HttpModelRegistryClient.map(409).getClass());
    }
}
