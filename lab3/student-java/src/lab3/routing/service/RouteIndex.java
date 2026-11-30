package lab3.routing.service;

import lab3.routing.model.FlightTimetable;
import lab3.routing.model.RouteQuery;

import java.util.Arrays;

/** Flight lists ordered by departure minute and id, once per airport and per directed segment. */
public final class RouteIndex {
    final FlightTimetable schedule;
    private final long[][] outgoing, segments;
    private final int[] minPrice;

    public RouteIndex(FlightTimetable schedule) {
        this.schedule = schedule;
        int n = schedule.airportCount();
        int[] airportSizes = new int[n], segmentSizes = new int[n * n];
        minPrice = new int[n * n];
        Arrays.fill(minPrice, Integer.MAX_VALUE);
        for (int id = 0; id < schedule.flightCount(); id++) {
            int from = schedule.from(id), segment = from * n + schedule.to(id);
            airportSizes[from]++;
            segmentSizes[segment]++;
            minPrice[segment] = Math.min(minPrice[segment], schedule.price(id));
        }
        outgoing = allocate(airportSizes);
        segments = allocate(segmentSizes);
        for (int id = 0; id < schedule.flightCount(); id++) {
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

    long[] departures(int airport) { return outgoing[airport]; }

    int segment(int from, int to) { return from * schedule.airportCount() + to; }

    long[] departuresOn(int segment) { return segments[segment]; }

    int minimumPrice(int segment) { return minPrice[segment]; }

    int firstDeparture(RouteQuery query) {
        return startAt(outgoing[query.from()], query.firstDepartureMinute());
    }

    int endDeparture(RouteQuery query) {
        return startAt(outgoing[query.from()], query.endDepartureMinute());
    }

    public int firstFlightCount(RouteQuery query) {
        return endDeparture(query) - firstDeparture(query);
    }
}
