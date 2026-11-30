package lab3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class Stage1 {
    record Query(int number, int from, int to, int day) {}

    static List<Query> readQueries(Schedule schedule, Path file) throws Exception {
        List<Query> queries = new ArrayList<>();
        for (String line : Files.readAllLines(file)) {
            if (line.isBlank()) continue;
            String[] fields = line.strip().split("\\s+");
            int from = schedule.airportId(fields[0]), to = schedule.airportId(fields[1]);
            if (from < 0 || to < 0) throw new IllegalArgumentException("unknown airport in " + line);
            queries.add(new Query(queries.size() + 1, from, to, Integer.parseInt(fields[2])));
        }
        return queries;
    }

    public static void main(String[] args) throws Exception {
        RouteSearch.Mode mode = RouteSearch.Mode.sequential;
        int threads = Runtime.getRuntime().availableProcessors(), threshold = 2;
        Path data = Path.of("../data");
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--mode" -> mode = RouteSearch.Mode.valueOf(args[++i]);
                case "--threads" -> threads = Integer.parseInt(args[++i]);
                case "--threshold" -> threshold = Integer.parseInt(args[++i]);
                case "--data" -> data = Path.of(args[++i]);
                default -> throw new IllegalArgumentException("unknown option " + args[i]);
            }
        }
        Schedule schedule = Schedule.open(data.resolve("schedule.bin"));
        RouteIndex index = new RouteIndex(schedule);
        try (RouteSearch search = new RouteSearch(index, mode, threads, threshold)) {
            for (Query q : readQueries(schedule, data.resolve("queries.txt"))) {
                long start = System.nanoTime();
                RouteIndex.Result result = search.search(q.from, q.to, q.day, null);
                double ms = (System.nanoTime() - start) / 1e6;
                System.out.printf(Locale.ROOT, "Q%d %s %s %d count=%d ms=%.3f%n", q.number,
                        schedule.airportCode(q.from), schedule.airportCode(q.to), q.day, result.count, ms);
                for (int i = 0; i < result.size; i++) {
                    RouteIndex.Route route = result.top[i];
                    System.out.printf("  %d %d %s%n", route.price(), route.duration(), route.ids());
                }
            }
        }
    }
}
