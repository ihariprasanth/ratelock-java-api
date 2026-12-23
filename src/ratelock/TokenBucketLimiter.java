package ratelock;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Thread-safe Token Bucket rate limiter keyed by client/tenant ID.
 */
public class TokenBucketLimiter {
    private static final class Bucket {
        double tokens;
        long lastRefillNanos;

        Bucket(double capacity, long nowNanos) {
            this.tokens = capacity;
            this.lastRefillNanos = nowNanos;
        }
    }

    private final double capacity;
    private final double refillPerSecond;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final LongAdder allowedCount = new LongAdder();
    private final LongAdder rejectedCount = new LongAdder();

    public TokenBucketLimiter(double capacity, double refillPerSecond) {
        if (capacity <= 0 || refillPerSecond <= 0) {
            throw new IllegalArgumentException("Capacity and refill rate must be positive");
        }
        this.capacity = capacity;
        this.refillPerSecond = refillPerSecond;
    }

    public Decision tryAcquire(String key) {
        return tryAcquire(key, System.nanoTime());
    }

    public Decision tryAcquire(String key, long nowNanos) {
        Bucket bucket = buckets.computeIfAbsent(key, k -> new Bucket(capacity, nowNanos));
        synchronized (bucket) {
            double elapsedSec = Math.max(0.0, (nowNanos - bucket.lastRefillNanos) / 1_000_000_000.0);
            bucket.tokens = Math.min(capacity, bucket.tokens + elapsedSec * refillPerSecond);
            bucket.lastRefillNanos = nowNanos;

            if (bucket.tokens >= 1.0) {
                bucket.tokens -= 1.0;
                allowedCount.increment();
                return new Decision(true, (int) Math.floor(bucket.tokens), 0L);
            }
            rejectedCount.increment();
            double missing = 1.0 - bucket.tokens;
            long retryAfterMs = (long) Math.ceil((missing / refillPerSecond) * 1000.0);
            return new Decision(false, 0, retryAfterMs);
        }
    }

    public long getAllowedCount() {
        return allowedCount.sum();
    }

    public long getRejectedCount() {
        return rejectedCount.sum();
    }

    public record Decision(boolean allowed, int remaining, long retryAfterMs) {}
}
