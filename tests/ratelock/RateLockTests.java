package ratelock;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/**
 * Dependency-free test runner verifying TokenBucket, SlidingWindow, HMAC signing, and HTTP 429 behavior.
 */
public class RateLockTests {
    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("FAIL: " + msg);
        }
    }

    public static void main(String[] args) throws Exception {
        // 1. TokenBucket burst & refill
        TokenBucketLimiter tb = new TokenBucketLimiter(2.0, 1.0);
        long t0 = 1_000_000_000L;
        assertTrue(tb.tryAcquire("c1", t0).allowed(), "1st token allowed");
        assertTrue(tb.tryAcquire("c1", t0).allowed(), "2nd token allowed");
        TokenBucketLimiter.Decision denied = tb.tryAcquire("c1", t0);
        assertTrue(!denied.allowed() && denied.retryAfterMs() >= 900, "3rd denied with retry-after");
        assertTrue(tb.tryAcquire("c1", t0 + 1_000_000_000L).allowed(), "refilled after 1s");

        // 2. SlidingWindow exact boundary
        SlidingWindowLimiter sw = new SlidingWindowLimiter(2, 1000L);
        assertTrue(sw.tryAcquire("u1", 100).allowed(), "sw 1st allowed");
        assertTrue(sw.tryAcquire("u1", 500).allowed(), "sw 2nd allowed");
        assertTrue(!sw.tryAcquire("u1", 600).allowed(), "sw 3rd blocked");
        assertTrue(sw.tryAcquire("u1", 1100).allowed(), "sw expired slot reopened");

        // 3. HMAC-SHA256 signing & constant-time verification
        String sig = WebhookSigner.signHex("topsecret", "{\"event\":\"paid\"}");
        assertTrue(WebhookSigner.verify("topsecret", "{\"event\":\"paid\"}", sig), "valid sig");
        assertTrue(!WebhookSigner.verify("wrong", "{\"event\":\"paid\"}", sig), "invalid secret rejected");

        // 4. Live loopback HTTP server
        RateLockServer srv = new RateLockServer(0, 1.0, 0.2, "test-secret");
        int port = srv.start();
        try {
            HttpClient client = HttpClient.newHttpClient();
            HttpResponse<String> r1 = client.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/check"))
                    .header("X-Client-Id", "alice").GET().build(),
                HttpResponse.BodyHandlers.ofString()
            );
            HttpResponse<String> r2 = client.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/check"))
                    .header("X-Client-Id", "alice").GET().build(),
                HttpResponse.BodyHandlers.ofString()
            );
            assertTrue(r1.statusCode() == 200, "first HTTP check 200");
            assertTrue(r2.statusCode() == 429, "second HTTP check 429");
        } finally {
            srv.stop();
        }
        System.out.println("All ratelock-java-api tests passed.");
    }
}
