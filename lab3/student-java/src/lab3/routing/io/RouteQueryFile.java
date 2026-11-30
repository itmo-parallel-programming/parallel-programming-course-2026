package lab3.routing.io;

import lab3.Schedule;
import lab3.routing.model.RouteQuery;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class RouteQueryFile {
    private RouteQueryFile() {}

    public static List<RouteQuery> read(Schedule schedule, Path file) throws IOException {
        List<RouteQuery> queries = new ArrayList<>();
        for (String line : Files.readAllLines(file)) {
            if (line.isBlank()) continue;
            String[] fields = line.strip().split("\\s+");
            int from = schedule.airportId(fields[0]), to = schedule.airportId(fields[1]);
            if (from < 0 || to < 0) throw new IllegalArgumentException("unknown airport in " + line);
            queries.add(new RouteQuery(from, to, Integer.parseInt(fields[2])));
        }
        return queries;
    }
}
