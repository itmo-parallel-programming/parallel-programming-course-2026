package lab3.routing.service;

import lab3.routing.model.RouteMatches;
import lab3.routing.model.RouteQuery;

import java.util.concurrent.atomic.AtomicInteger;

/** Each execution strategy scans disjoint ranges of first flights using the same route rules. */
public abstract class RouteSearch implements AutoCloseable {
    public enum Mode { sequential, fixed, forkjoin }

    public record Work(long[] nanos, long[] routes) {
        public Work(int threads) { this(new long[threads], new long[threads]); }
    }

    private final RouteIndex index;
    private final RouteEnumerator enumerator;
    private final ThreadLocal<Integer> workerId;

    RouteSearch(RouteIndex index) {
        this.index = index;
        enumerator = new RouteEnumerator(index);
        AtomicInteger nextId = new AtomicInteger();
        workerId = ThreadLocal.withInitial(nextId::getAndIncrement);
    }

    public static RouteSearch open(RouteIndex index, Mode mode, int threads, int threshold) {
        if (threads < 1 || threshold < 1) throw new IllegalArgumentException("positive threads and threshold required");
        return switch (mode) {
            case sequential -> new SequentialRouteSearch(index);
            case fixed -> new FixedRouteSearch(index, threads);
            case forkjoin -> new ForkJoinRouteSearch(index, threads, threshold);
        };
    }

    public final RouteMatches search(RouteQuery query, Work work) throws Exception {
        return execute(query, index.firstDeparture(query), index.endDeparture(query), work);
    }

    abstract RouteMatches execute(RouteQuery query, int begin, int end, Work work) throws Exception;

    final RouteMatches scan(RouteQuery query, int begin, int end, Work work) {
        if (work == null) return enumerator.scan(query.from(), query.to(), begin, end);
        int worker = workerId.get();
        long start = System.nanoTime();
        RouteMatches result = enumerator.scan(query.from(), query.to(), begin, end);
        work.nanos()[worker] += System.nanoTime() - start;
        work.routes()[worker] += result.count();
        return result;
    }

    @Override public abstract void close();
}
