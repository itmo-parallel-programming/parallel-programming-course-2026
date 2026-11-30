package lab3;

import lab3.pricing.service.PricingMetrics;
import lab3.pricing.service.PricingService;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Wires the lab's public aggregator contract to the live pricing service. */
public final class StudentAggregator implements Aggregator {
    private final PricingService pricing;
    private final PricingMetrics metrics;

    public StudentAggregator(Kit kit) {
        int reserveMs = kit.intOption("reserveMs", 12);
        ExecutorService workers = switch (kit.options().getOrDefault("mode", "virtual")) {
            case "blocking" -> Executors.newFixedThreadPool(kit.intOption("pool", 128));
            case "virtual" -> Executors.newVirtualThreadPerTaskExecutor();
            default -> throw new IllegalArgumentException("mode must be blocking or virtual");
        };
        metrics = new PricingMetrics(kit.intOption("stats", 0) != 0, kit.limits().keySet());
        pricing = new PricingService(kit.client(), kit.limits(), workers, Duration.ofMillis(reserveMs), metrics);
    }

    @Override public CompletableFuture<Answer> search(Search search) {
        return pricing.search(search);
    }

    @Override public void close() {
        pricing.close();
        metrics.printTo(System.err);
    }
}
