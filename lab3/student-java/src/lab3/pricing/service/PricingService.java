package lab3.pricing.service;

import lab3.Answer;
import lab3.PriceKey;
import lab3.PriceResult;
import lab3.Search;
import lab3.pricing.model.FareSearch;

import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicBoolean;

import static java.util.concurrent.TimeUnit.NANOSECONDS;

public final class PricingService implements AutoCloseable {
    private final AirlineRequests airlines;
    private final ExecutorService workers;
    private final ScheduledThreadPoolExecutor timer = new ScheduledThreadPoolExecutor(1);
    private final PricingMetrics metrics;
    private final long reserveNanos;

    public PricingService(AirlineFareGateway gateway, Map<String, Integer> limits, ExecutorService workers,
                          Duration reserve, PricingMetrics metrics) {
        if (reserve.isNegative() || reserve.isZero() || reserve.compareTo(Duration.ofMillis(300)) >= 0) {
            throw new IllegalArgumentException("0 < reserveMs < 300");
        }
        this.airlines = new AirlineRequests(gateway, limits, metrics);
        this.workers = workers;
        this.reserveNanos = reserve.toNanos();
        this.metrics = metrics;
        timer.setRemoveOnCancelPolicy(true);
    }

    public CompletableFuture<Answer> search(Search search) {
        long cutoff = search.deadlineNanos() - reserveNanos;
        FareSearch fares = new FareSearch(search);
        Map<PriceKey, Request> requests = new LinkedHashMap<>();
        for (PriceKey key : fares.requiredQuotes()) requests.put(key, new Request(key, search.id(), cutoff));
        metrics.searchStarted(requests.size());

        // Only queued work expires here. An active call owns its cancellation and airline permit.
        ScheduledFuture<?> expiry = timer.schedule(() -> requests.values().forEach(Request::expireIfQueued),
                cutoff - System.nanoTime(), NANOSECONDS);
        CompletableFuture<Void> all = CompletableFuture.allOf(requests.values().stream().map(r -> r.result)
                .toArray(CompletableFuture<?>[]::new));
        requests.values().forEach(workers::execute);
        return all.whenComplete((unused, error) -> expiry.cancel(false)).thenApply(unused -> {
            Map<PriceKey, PriceResult> quotes = new HashMap<>(requests.size());
            requests.forEach((key, request) -> quotes.put(key, request.result.join()));
            return fares.settle(quotes);
        });
    }

    private final class Request implements Runnable {
        final PriceKey key;
        final long id, cutoff;
        final AtomicBoolean claimed = new AtomicBoolean();
        final CompletableFuture<PriceResult> result = new CompletableFuture<>();

        Request(PriceKey key, long id, long cutoff) {
            this.key = key;
            this.id = id;
            this.cutoff = cutoff;
        }

        void expireIfQueued() {
            if (claimed.compareAndSet(false, true)) {
                metrics.queuedRequestExpired();
                result.complete(PriceResult.TIMEOUT);
            }
        }

        @Override public void run() {
            if (System.nanoTime() >= cutoff) {
                expireIfQueued();
                return;
            }
            if (!claimed.compareAndSet(false, true)) return;
            try {
                result.complete(airlines.fetch(key, id, cutoff));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                result.complete(PriceResult.TIMEOUT);
            } catch (RuntimeException e) {
                result.completeExceptionally(e);
            }
        }
    }

    @Override public void close() {
        workers.close();
        timer.close();
    }
}
