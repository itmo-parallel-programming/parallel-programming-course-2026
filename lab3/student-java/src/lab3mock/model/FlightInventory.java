package lab3mock.model;

import lab3.Schedule;

import java.util.Arrays;

/** Simulated airline inventory indexed by carrier, departure airport, arrival airport and day. */
public final class FlightInventory {
    private final int airportCount;
    private final long[] index;

    public FlightInventory(Schedule schedule) {
        airportCount = schedule.nAirports;
        index = new long[schedule.nFlights];
        for (int id = 0; id < schedule.nFlights; id++) {
            long segment = segmentKey(schedule.airline(id), schedule.from(id), schedule.to(id), schedule.dep(id) / 1440);
            index[id] = segment << 24 | id;
        }
        Arrays.parallelSort(index);
    }

    private long segmentKey(int al, int from, int to, int day) {
        return (((long) al * airportCount + from) * airportCount + to) * 16 + day;
    }

    /** Flight ids of airline al on from->to departing on day. */
    public int[] flights(int al, int from, int to, int day) {
        long k = segmentKey(al, from, to, day);
        int lo = lowerBound(k << 24), hi = lowerBound((k + 1) << 24);
        int[] r = new int[hi - lo];
        for (int i = lo; i < hi; i++) r[i - lo] = (int) (index[i] & 0xFFFFFF);
        return r;
    }

    private int lowerBound(long v) {
        int lo = 0, hi = index.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (index[mid] < v) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }
}
