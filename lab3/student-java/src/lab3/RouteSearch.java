package lab3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** The three strategies share the same route enumeration and top-10 reduction. */
final class RouteSearch implements AutoCloseable {
    enum Mode { sequential, fixed, forkjoin }
    record Work(long[] nanos, long[] routes) {
        Work(int threads) { this(new long[threads], new long[threads]); }
    }

    private final RouteIndex index;
    private final Mode mode;
    private final int threads, threshold;
    private final ExecutorService fixed;
    private final ForkJoinPool forkJoin;
    private final ThreadLocal<Integer> workerId;

    RouteSearch(RouteIndex index, Mode mode, int threads, int threshold) {
        if (threads < 1 || threshold < 1) throw new IllegalArgumentException("positive threads and threshold required");
        this.index = index;
        this.mode = mode;
        this.threads = threads;
        this.threshold = threshold;
        AtomicInteger nextId = new AtomicInteger();
        workerId = ThreadLocal.withInitial(nextId::getAndIncrement);
        fixed = mode == Mode.fixed ? Executors.newFixedThreadPool(threads) : null;
        forkJoin = mode == Mode.forkjoin ? new ForkJoinPool(threads,
                ForkJoinPool.defaultForkJoinWorkerThreadFactory, null, false,
                threads, threads, 1, pool -> true, 60, TimeUnit.SECONDS) : null;
    }

    RouteIndex.Result search(int from, int to, int day, Work work) throws Exception {
        long[] first = index.outgoing[from];
        int lo = RouteIndex.startAt(first, day * 1440);
        int hi = RouteIndex.startAt(first, (day + 1) * 1440);
        return switch (mode) {
            case sequential -> leaf(from, to, lo, hi, work);
            case fixed -> {
                List<Future<RouteIndex.Result>> parts = new ArrayList<>();
                int n = Math.min(threads, hi - lo);
                for (int i = 0; i < n; i++) {
                    int begin = lo + (int) ((long) (hi - lo) * i / n);
                    int end = lo + (int) ((long) (hi - lo) * (i + 1) / n);
                    parts.add(fixed.submit(() -> leaf(from, to, begin, end, work)));
                }
                RouteIndex.Result result = new RouteIndex.Result();
                for (Future<RouteIndex.Result> part : parts) result.merge(part.get());
                yield result;
            }
            case forkjoin -> forkJoin.invoke(new Task(from, to, lo, hi, work));
        };
    }

    private RouteIndex.Result leaf(int from, int to, int lo, int hi, Work work) {
        if (work == null) return index.scan(from, to, lo, hi);
        int id = workerId.get();
        long start = System.nanoTime();
        RouteIndex.Result result = index.scan(from, to, lo, hi);
        work.nanos[id] += System.nanoTime() - start;
        work.routes[id] += result.count;
        return result;
    }

    private final class Task extends RecursiveTask<RouteIndex.Result> {
        private final int from, to, lo, hi;
        private final Work work;

        Task(int from, int to, int lo, int hi, Work work) {
            this.from = from;
            this.to = to;
            this.lo = lo;
            this.hi = hi;
            this.work = work;
        }

        @Override protected RouteIndex.Result compute() {
            if (hi - lo <= threshold) return leaf(from, to, lo, hi, work);
            int mid = (lo + hi) >>> 1;
            Task left = new Task(from, to, lo, mid, work);
            left.fork();
            return new Task(from, to, mid, hi, work).compute().merge(left.join());
        }
    }

    @Override public void close() {
        if (fixed != null) fixed.close();
        if (forkJoin != null) forkJoin.close();
    }
}
