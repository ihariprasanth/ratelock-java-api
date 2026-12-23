# ratelock-java-api

A **Java 21** virtual-thread HTTP rate-limiting microservice implementing **Token Bucket** and **Sliding Window Log** algorithms plus **HMAC-SHA256 webhook signing** with constant-time verification — zero external framework dependencies.

## Architecture

```mermaid
flowchart LR
    Req["HTTP Client"] --> Srv["Java 21 HttpServer<br/>Virtual Threads"]
    Srv --> TB["TokenBucketLimiter<br/>burst + steady refill"]
    Srv --> SW["SlidingWindowLimiter<br/>exact rolling window"]
    Srv --> HM["WebhookSigner<br/>HMAC-SHA256 + MessageDigest.isEqual"]
    TB --> Met["/metrics JSON"]
```

## Build & Test

Requires JDK 21+.

```bash
javac -d out src/ratelock/*.java tests/ratelock/*.java
java -cp out ratelock.RateLockTests
java -cp out ratelock.RateLockServer
```

## Deployment Note

Includes a multi-stage non-root `Dockerfile` compatible with **Render** free Docker Web Service (spins down after idle period).

## License

MIT License — see [LICENSE](LICENSE).
