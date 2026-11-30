package lab3.routing.model;

public record RouteQuery(int from, int to, int day) {
    public RouteQuery {
        if (from < 0 || to < 0 || day < 0 || day > 6) throw new IllegalArgumentException("Invalid airport or departure day");
    }

    public int firstDepartureMinute() { return day * 1440; }
    public int endDepartureMinute() { return (day + 1) * 1440; }
}
