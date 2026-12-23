package ratelock;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

/**
 * Lightweight Java 21 HTTP API exposing rate-limit checks, metrics, and HMAC signing.
 */
public class RateLockServer {
    private final TokenBucketLimiter limiter;
    private final String hmacSecret;
    private final HttpServer server;

    public RateLockServer(int port, double capacity, double refillPerSec, String hmacSecret) throws IOException {
        this.limiter = new TokenBucketLimiter(capacity, refillPerSec);
        this.hmacSecret = hmacSecret;
        this.server = HttpServer.create(new InetSocketAddress(port), 0);
        this.server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        this.server.createContext("/health", this::handleHealth);
        this.server.createContext("/check", this::handleCheck);
        this.server.createContext("/metrics", this::handleMetrics);
        this.server.createContext("/sign", this::handleSign);
    }

    private void handleHealth(HttpExchange ex) throws IOException {
        sendJson(ex, 200, "{\"status\":\"ok\",\"service\":\"ratelock-java-api\"}");
    }

    private void handleCheck(HttpExchange ex) throws IOException {
        String client = ex.getRequestHeaders().getFirst("X-Client-Id");
        if (client == null || client.isBlank()) {
            client = ex.getRemoteAddress().getAddress().getHostAddress();
        }
        TokenBucketLimiter.Decision d = limiter.tryAcquire(client);
        ex.getResponseHeaders().set("X-RateLimit-Remaining", String.valueOf(d.remaining()));
        if (!d.allowed()) {
            ex.getResponseHeaders().set("Retry-After-Ms", String.valueOf(d.retryAfterMs()));
            sendJson(ex, 429, "{\"allowed\":false,\"remaining\":0,\"retry_after_ms\":" + d.retryAfterMs() + "}");
            return;
        }
        sendJson(ex, 200, "{\"allowed\":true,\"remaining\":" + d.remaining() + "}");
    }

    private void handleMetrics(HttpExchange ex) throws IOException {
        String body = "{\"allowed\":" + limiter.getAllowedCount()
            + ",\"rejected\":" + limiter.getRejectedCount() + "}";
        sendJson(ex, 200, body);
    }

    private void handleSign(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"method_not_allowed\"}");
            return;
        }
        String payload = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String sig = WebhookSigner.signHex(hmacSecret, payload);
        sendJson(ex, 200, "{\"signature\":\"sha256=" + sig + "\"}");
    }

    private static void sendJson(HttpExchange ex, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    public int start() {
        server.start();
        return server.getAddress().getPort();
    }

    public void stop() {
        server.stop(0);
    }

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        String secret = System.getenv().getOrDefault("WEBHOOK_SECRET", "local-dev-secret");
        RateLockServer srv = new RateLockServer(port, 10.0, 2.0, secret);
        int bound = srv.start();
        System.out.println("ratelock-java-api listening on port " + bound);
    }
}
