package ratelock;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe Sliding Window Log rate limiter for exact burst enforcement.
 */
public class SlidingWindowLimiter {
    private final int maxRequests;
    private final long windowMillis;
    private final ConcurrentHashMap<String, Deque<Long>> windows = new ConcurrentHashMap<>();

    public SlidingWindowLimiter(int maxRequests, long windowMillis) {
        if (maxRequests <= 0 || windowMillis <= 0) {
            throw new IllegalArgumentException("maxRequests and windowMillis must be positive");
        }
        this.maxRequests = maxRequests;
        this.windowMillis = windowMillis;
    }

    public TokenBucketLimiter.Decision tryAcquire(String key, long nowMillis) {
        Deque<Long> timestamps = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            long cutoff = nowMillis - windowMillis;
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
                timestamps.pollFirst();
            }
            if (timestamps.size() < maxRequests) {
                timestamps.addLast(nowMillis);
                return new TokenBucketLimiter.Decision(true, maxRequests - timestamps.size(), 0L);
            }
            long retryAfterMs = Math.max(1L, (timestamps.peekFirst() + windowMillis) - nowMillis);
            return new TokenBucketLimiter.Decision(false, 0, retryAfterMs);
        }
    }
}
