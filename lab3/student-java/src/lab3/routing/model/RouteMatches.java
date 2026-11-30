package lab3.routing.model;

import java.util.Arrays;
import java.util.List;

public final class RouteMatches {
    private static final int TOP = 10;
    private long count;
    private final ScheduledRoute[] top = new ScheduledRoute[TOP];
    private int size;

    public long count() { return count; }

    public void addCount(int routes) {
        if (routes < 0) throw new IllegalArgumentException("negative route count");
        count += routes;
    }

    public List<ScheduledRoute> topRoutes() {
        return List.copyOf(Arrays.asList(top).subList(0, size));
    }

    public int worstPrice() {
        return size == TOP ? top[TOP - 1].price() : Integer.MAX_VALUE;
    }

    public void offer(ScheduledRoute route) {
        if (size == TOP && route.compareTo(top[TOP - 1]) >= 0) return;
        int pos = Math.min(size, TOP - 1);
        while (pos > 0 && route.compareTo(top[pos - 1]) < 0) {
            top[pos] = top[pos - 1];
            pos--;
        }
        top[pos] = route;
        if (size < TOP) size++;
    }

    public RouteMatches merge(RouteMatches part) {
        count += part.count;
        for (int i = 0; i < part.size; i++) offer(part.top[i]);
        return this;
    }
}
