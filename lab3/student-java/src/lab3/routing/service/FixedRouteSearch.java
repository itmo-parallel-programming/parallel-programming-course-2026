package lab3.routing.service;

import lab3.routing.model.RouteMatches;
import lab3.routing.model.RouteQuery;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

final class FixedRouteSearch extends RouteSearch {
    private final int threads;
    private final ExecutorService pool;

    FixedRouteSearch(RouteIndex index, int threads) {
        super(index);
        this.threads = threads;
        pool = Executors.newFixedThreadPool(threads);
    }

    @Override RouteMatches execute(RouteQuery query, int begin, int end, Work work) throws Exception {
        int length = end - begin;
        int parts = Math.min(threads, length);
        List<Future<RouteMatches>> results = new ArrayList<>(parts);
        for (int i = 0; i < parts; i++) {
            int from = begin + (int) ((long) length * i / parts);
            int to = begin + (int) ((long) length * (i + 1) / parts);
            results.add(pool.submit(() -> scan(query, from, to, work)));
        }
        RouteMatches matches = new RouteMatches();
        for (Future<RouteMatches> result : results) matches.merge(result.get());
        return matches;
    }

    @Override public void close() { pool.close(); }
}
