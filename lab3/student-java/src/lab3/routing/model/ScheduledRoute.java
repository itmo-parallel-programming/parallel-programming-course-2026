package lab3.routing.model;

public record ScheduledRoute(int price, int duration, int first, int second, int third) implements Comparable<ScheduledRoute> {
    public ScheduledRoute {
        if (price < 0 || duration < 0 || first < 0 || second < -1 || third < -1 || (second == -1 && third != -1)) {
            throw new IllegalArgumentException("Invalid route price, duration or flight sequence");
        }
    }

    public ScheduledRoute(int price, int duration, int first) {
        this(price, duration, first, -1, -1);
    }

    public ScheduledRoute(int price, int duration, int first, int second) {
        this(price, duration, first, second, -1);
    }

    @Override public int compareTo(ScheduledRoute other) {
        int c = Integer.compare(price, other.price);
        if (c == 0) c = Integer.compare(duration, other.duration);
        if (c == 0) c = Integer.compare(first, other.first);
        if (c == 0) c = Integer.compare(second, other.second);
        if (c == 0) c = Integer.compare(third, other.third);
        return c;
    }

    public String ids() {
        return first + (second < 0 ? "" : "-" + second) + (third < 0 ? "" : "-" + third);
    }
}
