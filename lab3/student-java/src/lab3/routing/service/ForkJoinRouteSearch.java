package lab3.routing.service;

import lab3.routing.model.RouteMatches;
import lab3.routing.model.RouteQuery;

import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveTask;
import java.util.concurrent.TimeUnit;

final class ForkJoinRouteSearch extends RouteSearch {
    private final ForkJoinPool pool;
    private final int threshold;

    ForkJoinRouteSearch(RouteIndex index, int threads, int threshold) {
        super(index);
        this.threshold = threshold;
        pool = new ForkJoinPool(threads, ForkJoinPool.defaultForkJoinWorkerThreadFactory, null, false,
                threads, threads, 1, ignored -> true, 60, TimeUnit.SECONDS);
    }

    @Override RouteMatches execute(RouteQuery query, int begin, int end, Work work) {
        return pool.invoke(new Task(query, begin, end, work));
    }

    private final class Task extends RecursiveTask<RouteMatches> {
        private final RouteQuery query;
        private final int begin, end;
        private final Work work;

        Task(RouteQuery query, int begin, int end, Work work) {
            this.query = query;
            this.begin = begin;
            this.end = end;
            this.work = work;
        }

        @Override protected RouteMatches compute() {
            if (end - begin <= threshold) return scan(query, begin, end, work);
            int mid = (begin + end) >>> 1;
            Task left = new Task(query, begin, mid, work);
            left.fork();
            return new Task(query, mid, end, work).compute().merge(left.join());
        }
    }

    @Override public void close() { pool.close(); }
}
