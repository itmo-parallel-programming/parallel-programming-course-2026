package lab3;

import lab3.routing.io.RouteQueryFile;
import lab3.routing.model.RouteMatches;
import lab3.routing.model.RouteQuery;
import lab3.routing.model.ScheduledRoute;
import lab3.routing.service.RouteIndex;
import lab3.routing.service.RouteSearch;

import java.nio.file.Path;
import java.util.Locale;

public final class Stage1 {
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
        try (RouteSearch search = RouteSearch.open(index, mode, threads, threshold)) {
            int number = 0;
            for (RouteQuery query : RouteQueryFile.read(schedule, data.resolve("queries.txt"))) {
                long start = System.nanoTime();
                RouteMatches result = search.search(query, null);
                double ms = (System.nanoTime() - start) / 1e6;
                System.out.printf(Locale.ROOT, "Q%d %s %s %d count=%d ms=%.3f%n", ++number,
                        schedule.airportCode(query.from()), schedule.airportCode(query.to()), query.day(), result.count(), ms);
                for (ScheduledRoute route : result.topRoutes()) {
                    System.out.printf("  %d %d %s%n", route.price(), route.duration(), route.ids());
                }
            }
        }
    }
}
