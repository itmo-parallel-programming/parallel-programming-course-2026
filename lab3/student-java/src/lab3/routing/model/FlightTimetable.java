package lab3.routing.model;

/** Read-only scheduled flights, addressed by flight id. Times are absolute minutes. */
public interface FlightTimetable {
    int airportCount();
    int flightCount();
    int from(int flight);
    int to(int flight);
    int dep(int flight);
    int arr(int flight);
    int price(int flight);
}
