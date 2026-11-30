package lab3;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;

import static java.util.concurrent.TimeUnit.NANOSECONDS;

/** One blocking get per active key, on either a fixed platform pool or virtual threads. */
public final class StudentAggregator implements Aggregator {
    private final AirlineClient client;
    private final ExecutorService workers;
    private final ScheduledThreadPoolExecutor timer = new ScheduledThreadPoolExecutor(1);
    private final Map<String, Airline> airlines = new LinkedHashMap<>();
    private final long reserve;
    private final boolean stats;
    private final LongAdder searches = new LongAdder(), keys = new LongAdder(), queuedExpired = new LongAdder();
    private final LongAdder attempts = new LongAdder(), serviceNanos = new LongAdder();

    private static final class Airline {
        final Semaphore slots;
        final LongAdder waits = new LongAdder(), waitNanos = new LongAdder(), expired = new LongAdder();

        Airline(int limit) {
            slots = new Semaphore(limit, true);
        }
    }

    public StudentAggregator(Kit kit) {
        client = kit.client();
        int reserveMs = kit.intOption("reserveMs", 12);
        if (reserveMs <= 0 || reserveMs >= 300) throw new IllegalArgumentException("0 < reserveMs < 300");
        reserve = TimeUnit.MILLISECONDS.toNanos(reserveMs);
        stats = kit.intOption("stats", 0) != 0;
        kit.limits().forEach((name, limit) -> airlines.put(name, new Airline(limit)));
        workers = switch (kit.options().getOrDefault("mode", "virtual")) {
            case "blocking" -> Executors.newFixedThreadPool(kit.intOption("pool", 128));
            case "virtual" -> Executors.newVirtualThreadPerTaskExecutor();
            default -> throw new IllegalArgumentException("mode must be blocking or virtual");
        };
        timer.setRemoveOnCancelPolicy(true);
    }

    private PriceResult fetch(PriceKey key, long id, long cutoff) throws InterruptedException {
        Airline airline = airlines.get(key.airline());
        long left = cutoff - System.nanoTime();
        if (left <= 0) return PriceResult.TIMEOUT;
        if (!airline.slots.tryAcquire(0, NANOSECONDS)) {
            long start = System.nanoTime();
            boolean acquired = airline.slots.tryAcquire(Math.max(0, cutoff - start), NANOSECONDS);
            if (stats) {
                airline.waits.increment();
                airline.waitNanos.add(System.nanoTime() - start);
                if (!acquired) airline.expired.increment();
            }
            if (!acquired) return PriceResult.TIMEOUT;
        }
        try {
            while ((left = cutoff - System.nanoTime()) > 0) {
                long start = System.nanoTime();
                PriceResult result = client.get(key, id, Duration.ofNanos(left));
                if (stats) {
                    attempts.increment();
                    serviceNanos.add(System.nanoTime() - start);
                }
                if (result.kind() != PriceResult.Kind.ERR) return result;
            }
            return PriceResult.TIMEOUT;
        } finally {
            // get has received the reply or written CANCEL before the slot can be reused.
            airline.slots.release();
        }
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
                if (stats) queuedExpired.increment();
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
                result.complete(fetch(key, id, cutoff));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                result.complete(PriceResult.TIMEOUT);
            } catch (RuntimeException e) {
                result.completeExceptionally(e);
            }
        }
    }

    @Override public CompletableFuture<Answer> search(Search search) {
        long cutoff = search.deadlineNanos() - reserve;
        Map<PriceKey, Request> requests = new LinkedHashMap<>();
        for (Search.Route route : search.routes()) {
            for (Flight flight : route.flights()) {
                requests.computeIfAbsent(flight.priceKey(), key -> new Request(key, search.id(), cutoff));
            }
        }
        if (stats) {
            searches.increment();
            keys.add(requests.size());
        }
        // A queued request can expire without waiting for a free platform thread.
        // An active one completes its own result only after get has cleaned up.
        ScheduledFuture<?> expiry = timer.schedule(() -> requests.values().forEach(Request::expireIfQueued),
                cutoff - System.nanoTime(), NANOSECONDS);
        CompletableFuture<Void> all = CompletableFuture.allOf(requests.values().stream().map(r -> r.result)
                .toArray(CompletableFuture<?>[]::new));
        requests.values().forEach(workers::execute);
        return all.whenComplete((unused, error) -> expiry.cancel(false)).thenApply(unused -> {
            List<Answer.RouteResult> routes = new ArrayList<>(search.routes().size());
            for (Search.Route route : search.routes()) routes.add(price(route, requests));
            return Answer.of(search, routes);
        });
    }

    private static Answer.RouteResult price(Search.Route route, Map<PriceKey, Request> requests) {
        int sum = 0;
        boolean complete = true;
        for (Flight flight : route.flights()) {
            PriceResult result = requests.get(flight.priceKey()).result.join();
            if (!result.ok()) {
                complete = false;
                continue;
            }
            int price = result.priceOf(flight.id());
            if (price < 0) return Answer.RouteResult.NO_SEATS;
            sum += price;
        }
        return complete ? Answer.RouteResult.priced(sum) : Answer.RouteResult.UNPRICED;
    }

    @Override public void close() {
        workers.close();
        timer.close();
        if (stats) {
            System.err.printf(Locale.ROOT,
                    "searches=%d keys=%d attempts=%d getMeanMs=%.3f queueExpired=%d%n",
                    searches.sum(), keys.sum(), attempts.sum(), serviceNanos.sum() / 1e6 / Math.max(1, attempts.sum()),
                    queuedExpired.sum());
            airlines.forEach((name, a) -> {
                if (a.waits.sum() > 0) System.err.printf(Locale.ROOT, "%s waits=%d waitMs=%.1f expired=%d%n",
                        name, a.waits.sum(), a.waitNanos.sum() / 1e6, a.expired.sum());
            });
        }
    }
}
