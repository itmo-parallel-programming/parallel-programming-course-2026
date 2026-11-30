package lab3.benchmark;

import lab3.Flight;
import lab3.Schedule;
import lab3.Search;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class BenchmarkInputs {
    private BenchmarkInputs() {}

    record Template(String from, String to, int day, List<Search.Route> routes) {}

    static List<Template> loadSearches(Path file, Schedule s) throws IOException {
        List<Template> list = new ArrayList<>();
        for (String line : Files.readAllLines(file)) {
            if (line.isBlank()) continue;
            int bar = line.indexOf('|');
            String[] head = line.substring(0, bar).trim().split("\\s+");
            List<Search.Route> routes = new ArrayList<>();
            for (String r : line.substring(bar + 1).trim().split("\\s+")) {
                List<Flight> fl = new ArrayList<>(3);
                for (String id : r.split("-")) fl.add(s.flight(Integer.parseInt(id)));
                routes.add(new Search.Route(List.copyOf(fl)));
            }
            list.add(new Template(head[1], head[2], Integer.parseInt(head[3]), List.copyOf(routes)));
        }
        return list;
    }

    static Map<String, Integer> loadLimits(Path airlinesConf) throws IOException {
        Map<String, Integer> m = new HashMap<>();
        for (String line : Files.readAllLines(airlinesConf)) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] p = line.split("\\s+");
            m.put(p[0], Integer.parseInt(p[1]));
        }
        return Map.copyOf(m);
    }
}
