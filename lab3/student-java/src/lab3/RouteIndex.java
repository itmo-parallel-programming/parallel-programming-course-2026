package lab3;

import java.util.Arrays;

/** Flight lists ordered by departure minute and id, once per airport and per directed segment. */
final class RouteIndex {
    static final int TOP = 10;
    private static final int MIN_CONNECTION = 60, MAX_CONNECTION = 360;
    final Schedule schedule;
    final long[][] outgoing, segments;
    private final int[] minPrice;

    RouteIndex(Schedule schedule) {
        this.schedule = schedule;
        int n = schedule.nAirports;
        int[] airportSizes = new int[n], segmentSizes = new int[n * n];
        minPrice = new int[n * n];
        Arrays.fill(minPrice, Integer.MAX_VALUE);
        for (int id = 0; id < schedule.nFlights; id++) {
            int from = schedule.from(id), segment = from * n + schedule.to(id);
            airportSizes[from]++;
            segmentSizes[segment]++;
            minPrice[segment] = Math.min(minPrice[segment], schedule.price(id));
        }
        outgoing = allocate(airportSizes);
        segments = allocate(segmentSizes);
        for (int id = 0; id < schedule.nFlights; id++) {
            int from = schedule.from(id), segment = from * n + schedule.to(id);
            long entry = ((long) schedule.dep(id) << 32) | id;
            outgoing[from][--airportSizes[from]] = entry;
            segments[segment][--segmentSizes[segment]] = entry;
        }
        for (long[] flights : outgoing) Arrays.sort(flights);
        for (long[] flights : segments) Arrays.sort(flights);
    }

    private static long[][] allocate(int[] sizes) {
        long[][] lists = new long[sizes.length][];
        long[] empty = new long[0];
        for (int i = 0; i < sizes.length; i++) lists[i] = sizes[i] == 0 ? empty : new long[sizes[i]];
        return lists;
    }

    static int startAt(long[] flights, int minute) {
        long key = (long) minute << 32;
        int lo = 0, hi = flights.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (flights[mid] < key) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    record Route(int price, int duration, int first, int second, int third) implements Comparable<Route> {
        @Override public int compareTo(Route other) {
            int c = Integer.compare(price, other.price);
            if (c == 0) c = Integer.compare(duration, other.duration);
            if (c == 0) c = Integer.compare(first, other.first);
            if (c == 0) c = Integer.compare(second, other.second);
            if (c == 0) c = Integer.compare(third, other.third);
            return c;
        }

        String ids() {
            return first + (second < 0 ? "" : "-" + second) + (third < 0 ? "" : "-" + third);
        }
    }

    static final class Result {
        long count;
        final Route[] top = new Route[TOP];
        int size;

        int worstPrice() {
            return size == TOP ? top[TOP - 1].price : Integer.MAX_VALUE;
        }

        void offer(Route route) {
            if (size == TOP && route.compareTo(top[TOP - 1]) >= 0) return;
            int pos = Math.min(size, TOP - 1);
            while (pos > 0 && route.compareTo(top[pos - 1]) < 0) {
                top[pos] = top[pos - 1];
                pos--;
            }
            top[pos] = route;
            if (size < TOP) size++;
        }

        Result merge(Result part) {
            count += part.count;
            for (int i = 0; i < part.size; i++) offer(part.top[i]);
            return this;
        }
    }

    Result scan(int from, int to, int lo, int hi) {
        Result result = new Result();
        if (from == to) return result;
        for (int i = lo; i < hi; i++) {
            int first = (int) outgoing[from][i];
            int via = schedule.to(first);
            if (via == from) continue;
            int price = schedule.price(first), dep = schedule.dep(first), arr = schedule.arr(first);
            if (via == to) {
                result.count++;
                result.offer(new Route(price, arr - dep, first, -1, -1));
                continue;
            }

            long[] next = outgoing[via];
            int begin = startAt(next, arr + MIN_CONNECTION);
            int end = startAt(next, arr + MAX_CONNECTION + 1);
            for (int j = begin; j < end; j++) {
                int second = (int) next[j];
                int stop = schedule.to(second);
                if (stop == from || stop == via) continue;
                int subtotal = price + schedule.price(second), arrival = schedule.arr(second);
                if (stop == to) {
                    result.count++;
                    if (subtotal <= result.worstPrice())
                        result.offer(new Route(subtotal, arrival - dep, first, second, -1));
                    continue;
                }

                int segment = stop * schedule.nAirports + to;
                long[] last = segments[segment];
                int low = startAt(last, arrival + MIN_CONNECTION);
                int high = startAt(last, arrival + MAX_CONNECTION + 1);
                result.count += high - low;
                // All these last legs count. Only inspect their prices if the prefix can enter the top.
                if (low == high || (long) subtotal + minPrice[segment] > result.worstPrice()) continue;
                for (int k = low; k < high; k++) {
                    int third = (int) last[k];
                    int total = subtotal + schedule.price(third);
                    if (total <= result.worstPrice())
                        result.offer(new Route(total, schedule.arr(third) - dep, first, second, third));
                }
            }
        }
        return result;
    }
}
