package lab3.benchmark;

import lab3.Schedule;
import lab3.routing.io.RouteQueryFile;
import lab3.routing.model.RouteMatches;
import lab3.routing.model.RouteQuery;
import lab3.routing.service.RouteIndex;
import lab3.routing.service.RouteSearch;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** Run from student-java with bench-routes.sh. CSV on stdout. */
public final class RouteBenchmark {
    private static final int WARMUP = 4, RUNS = 7, THRESHOLD = 2;
    private static final int[] QUERIES = {1, 2, 6, 16};

    private static void measure(String series, RouteIndex index, List<RouteQuery> queries,
                                RouteSearch.Mode mode, int threads, int threshold, int... numbers) throws Exception {
        try (RouteSearch engine = RouteSearch.open(index, mode, threads, threshold)) {
            for (int run = -WARMUP; run < RUNS; run++) {
                for (int number : numbers) {
                    RouteQuery q = queries.get(number - 1);
                    RouteSearch.Work work = series.equals("work") ? new RouteSearch.Work(threads) : null;
                    long start = System.nanoTime();
                    RouteMatches result = engine.search(q, work);
                    long elapsed = System.nanoTime() - start;
                    if (run < 0) continue;
                    if (work == null) {
                        row(series, mode, threads, threshold, number, run, elapsed, -1, 0, result.count());
                    } else {
                        if (Arrays.stream(work.routes()).sum() != result.count()) throw new AssertionError("worker count");
                        for (int i = 0; i < threads; i++) {
                            row(series, mode, threads, threshold, number, run, elapsed, i + 1,
                                    work.nanos()[i], work.routes()[i]);
                        }
                    }
                }
            }
        }
    }

    private static void row(String series, RouteSearch.Mode mode, int threads, int threshold, int number,
                            int run, long elapsed, int worker, long busy, long count) {
        System.out.printf(Locale.ROOT, "%s,%s,%d,%d,%d,%d,%d,%d,%d,%d%n",
                series, mode, threads, threshold, number, run + 1, elapsed, worker, busy, count);
    }

    public static void run(Path data) throws Exception {
        Schedule schedule = Schedule.open(data.resolve("schedule.bin"));
        RouteIndex index = new RouteIndex(schedule);
        List<RouteQuery> queries = RouteQueryFile.read(schedule, data.resolve("queries.txt"));
        int p = Runtime.getRuntime().availableProcessors();
        List<Integer> sizes = new ArrayList<>();
        for (int n = 1; n < p; n *= 2) sizes.add(n);
        sizes.add(p);
        sizes.add(2 * p);
        System.out.println("series,mode,threads,threshold,query,run,elapsed_ns,worker,busy_ns,routes");
        measure("scale", index, queries, RouteSearch.Mode.sequential, 1, THRESHOLD, QUERIES);
        for (int n : sizes) {
            for (RouteSearch.Mode mode : List.of(RouteSearch.Mode.fixed, RouteSearch.Mode.forkjoin))
                measure("scale", index, queries, mode, n, THRESHOLD, QUERIES);
        }
        int queryNumber = QUERIES[0];
        int width = index.firstFlightCount(queries.get(queryNumber - 1));
        TreeSet<Integer> thresholds = new TreeSet<>(List.of(1, 2, 4, 8, 16, 32, Math.max(1, width)));
        for (int threshold : thresholds)
            measure("threshold", index, queries, RouteSearch.Mode.forkjoin, p, threshold, queryNumber);
        for (RouteSearch.Mode mode : List.of(RouteSearch.Mode.fixed, RouteSearch.Mode.forkjoin))
            measure("work", index, queries, mode, p, 1, queryNumber);
    }
}
