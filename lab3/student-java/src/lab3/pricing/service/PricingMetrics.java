package lab3.pricing.service;

import java.io.PrintStream;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;

public final class PricingMetrics {
    private final boolean enabled;
    private final Map<String, Waits> airlines = new LinkedHashMap<>();
    private final LongAdder searches = new LongAdder(), keys = new LongAdder(), queuedExpired = new LongAdder();
    private final LongAdder attempts = new LongAdder(), serviceNanos = new LongAdder();

    private static final class Waits {
        final LongAdder count = new LongAdder(), nanos = new LongAdder(), expired = new LongAdder();
    }

    public PricingMetrics(boolean enabled, Iterable<String> airlineCodes) {
        this.enabled = enabled;
        if (enabled) {
            for (String code : airlineCodes) airlines.put(code, new Waits());
        }
    }

    void searchStarted(int quoteCount) {
        if (enabled) {
            searches.increment();
            keys.add(quoteCount);
        }
    }

    void queuedRequestExpired() {
        if (enabled) queuedExpired.increment();
    }

    void airlineResponded(long elapsed) {
        if (enabled) {
            attempts.increment();
            serviceNanos.add(elapsed);
        }
    }

    void waitedForSlot(String code, long elapsed, boolean acquired) {
        if (enabled) {
            Waits waits = airlines.get(code);
            waits.count.increment();
            waits.nanos.add(elapsed);
            if (!acquired) waits.expired.increment();
        }
    }

    public void printTo(PrintStream out) {
        if (!enabled) return;
        out.printf(Locale.ROOT, "searches=%d keys=%d attempts=%d getMeanMs=%.3f queueExpired=%d%n",
                searches.sum(), keys.sum(), attempts.sum(), serviceNanos.sum() / 1e6 / Math.max(1, attempts.sum()),
                queuedExpired.sum());
        airlines.forEach((code, waits) -> {
            if (waits.count.sum() > 0) out.printf(Locale.ROOT, "%s waits=%d waitMs=%.1f expired=%d%n",
                    code, waits.count.sum(), waits.nanos.sum() / 1e6, waits.expired.sum());
        });
    }
}
