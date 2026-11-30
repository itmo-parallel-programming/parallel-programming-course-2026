package lab3.pricing.service;

import lab3.PriceKey;
import lab3.PriceResult;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;

import static java.util.concurrent.TimeUnit.NANOSECONDS;

/** One concurrency limit per airline shared by all searches. */
final class AirlineRequests {
    private final AirlineFareGateway gateway;
    private final PricingMetrics metrics;
    private final Map<String, Semaphore> slots = new HashMap<>();

    AirlineRequests(AirlineFareGateway gateway, Map<String, Integer> limits, PricingMetrics metrics) {
        this.gateway = gateway;
        this.metrics = metrics;
        limits.forEach((airline, limit) -> slots.put(airline, new Semaphore(limit, true)));
    }

    PriceResult fetch(PriceKey key, long searchId, long cutoff) throws InterruptedException {
        if (System.nanoTime() >= cutoff) return PriceResult.TIMEOUT;
        Semaphore permits = slots.get(key.airline());
        if (!permits.tryAcquire(0, NANOSECONDS)) {
            long start = System.nanoTime();
            boolean acquired = permits.tryAcquire(Math.max(0, cutoff - start), NANOSECONDS);
            metrics.waitedForSlot(key.airline(), System.nanoTime() - start, acquired);
            if (!acquired) return PriceResult.TIMEOUT;
        }
        try {
            long start;
            while ((start = System.nanoTime()) < cutoff) {
                PriceResult quote = gateway.get(key, searchId, Duration.ofNanos(cutoff - start));
                metrics.airlineResponded(System.nanoTime() - start);
                if (quote.kind() != PriceResult.Kind.ERR) return quote;
            }
            return PriceResult.TIMEOUT;
        } finally {
            permits.release();
        }
    }
}
