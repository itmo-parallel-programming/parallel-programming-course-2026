package lab3.routing.service;

import lab3.routing.model.FlightTimetable;
import lab3.routing.model.RouteMatches;
import lab3.routing.model.ScheduledRoute;

import static lab3.routing.service.RouteIndex.startAt;

/** Enumerates acyclic itineraries with up to two connections, inclusive at both time bounds. */
final class RouteEnumerator {
    private static final int MIN_CONNECTION = 60;
    private static final int MAX_CONNECTION = 360;
    private final RouteIndex index;
    private final FlightTimetable schedule;

    RouteEnumerator(RouteIndex index) {
        this.index = index;
        this.schedule = index.schedule;
    }

    RouteMatches scan(int from, int to, int lo, int hi) {
        RouteMatches result = new RouteMatches();
        if (from == to) return result;
        for (int i = lo; i < hi; i++) {
            int first = (int) index.departures(from)[i];
            int via = schedule.to(first);
            if (via == from) continue;
            int price = schedule.price(first), dep = schedule.dep(first), arr = schedule.arr(first);
            if (via == to) {
                result.addCount(1);
                result.offer(new ScheduledRoute(price, arr - dep, first));
                continue;
            }

            long[] next = index.departures(via);
            int begin = startAt(next, arr + MIN_CONNECTION);
            int end = startAt(next, arr + MAX_CONNECTION + 1);
            for (int j = begin; j < end; j++) {
                int second = (int) next[j];
                int stop = schedule.to(second);
                if (stop == from || stop == via) continue;
                int subtotal = price + schedule.price(second), arrival = schedule.arr(second);
                if (stop == to) {
                    result.addCount(1);
                    if (subtotal <= result.worstPrice())
                        result.offer(new ScheduledRoute(subtotal, arrival - dep, first, second));
                    continue;
                }

                int segment = index.segment(stop, to);
                long[] last = index.departuresOn(segment);
                int low = startAt(last, arrival + MIN_CONNECTION);
                int high = startAt(last, arrival + MAX_CONNECTION + 1);
                result.addCount(high - low);
                // All these last legs count. Only inspect their prices if the prefix can enter the top.
                if (low == high || (long) subtotal + index.minimumPrice(segment) > result.worstPrice()) continue;
                for (int k = low; k < high; k++) {
                    int third = (int) last[k];
                    int total = subtotal + schedule.price(third);
                    if (total <= result.worstPrice())
                        result.offer(new ScheduledRoute(total, schedule.arr(third) - dep, first, second, third));
                }
            }
        }
        return result;
    }
}
