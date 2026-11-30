import lab3.Answer;
import lab3.Flight;
import lab3.PriceResult;
import lab3.Search;
import lab3.pricing.model.FareSearch;
import lab3.pricing.service.AirlineFareGateway;
import lab3.pricing.service.PricingMetrics;
import lab3.pricing.service.PricingService;
import lab3.routing.model.FlightTimetable;
import lab3.routing.model.RouteMatches;
import lab3.routing.model.RouteQuery;
import lab3.routing.model.ScheduledRoute;
import lab3.routing.service.RouteIndex;
import lab3.routing.service.RouteSearch;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class DomainRulesTest {
    public static void main(String[] args) throws Exception {
        connectionBoundsAndRouteOrder();
        quoteSettlement();
        overlappingSearchesShareAnAirlineLimit();
        System.out.println("Domain rules passed");
    }

    private static void connectionBoundsAndRouteOrder() throws Exception {
        FlightTimetable timetable = new FlightTimetable() {
            // origin, destination, departure, arrival, fare
            private final int[][] flights = {
                    {0, 1, 1430, 1450, 30},
                    {1, 3, 1509, 1570, 1}, {1, 3, 1510, 1571, 50},
                    {1, 3, 1810, 1850, 40}, {1, 3, 1811, 1900, 1},
                    {1, 0, 1550, 1580, 1}, {1, 2, 1550, 1600, 10},
                    {2, 3, 1660, 1700, 30}, {0, 3, 1680, 1800, 1},
                    {0, 3, 0, 100, 100}, {1, 3, 1510, 1571, 50}
            };
            public int airportCount() { return 4; }
            public int flightCount() { return flights.length; }
            public int from(int id) { return flights[id][0]; }
            public int to(int id) { return flights[id][1]; }
            public int dep(int id) { return flights[id][2]; }
            public int arr(int id) { return flights[id][3]; }
            public int price(int id) { return flights[id][4]; }
        };
        RouteIndex index = new RouteIndex(timetable);
        for (RouteSearch.Mode mode : RouteSearch.Mode.values()) {
            try (RouteSearch search = RouteSearch.open(index, mode, 3, 1)) {
                RouteMatches matches = search.search(new RouteQuery(0, 3, 0), null);
                equal(5L, matches.count());
                equal(List.of("0-6-7", "0-3", "0-2", "0-10", "9"),
                        matches.topRoutes().stream().map(ScheduledRoute::ids).toList());
                equal(1L, search.search(new RouteQuery(0, 3, 1), null).count());
                equal(0L, search.search(new RouteQuery(3, 0, 0), null).count());
            }
        }
    }

    private static void quoteSettlement() {
        Flight ab = new Flight(1, "SU", "AAA", "BBB", 100, 130, 1000);
        Flight bc = new Flight(2, "TK", "BBB", "CCC", 200, 300, 1500);
        Search.Route connection = new Search.Route(List.of(ab, bc));
        Flight ac = new Flight(3, "SU", "AAA", "CCC", 100, 160, 2000);
        Flight later = new Flight(4, "SU", "AAA", "CCC", 200, 260, 2000);
        List<Flight> legs = new ArrayList<>(List.of(ac));
        List<Search.Route> candidates = new ArrayList<>(List.of(connection, new Search.Route(legs),
                new Search.Route(List.of(later))));
        Search search = new Search(1, "AAA", "CCC", 0, candidates, 0);
        legs.clear();
        candidates.clear();
        FareSearch fares = new FareSearch(search);
        equal(List.of(ab.priceKey(), bc.priceKey(), ac.priceKey()), fares.requiredQuotes());

        PriceResult available = PriceResult.available(new int[]{ab.id()}, new int[]{150});
        PriceResult soldOut = PriceResult.available(new int[0], new int[0]);
        int[] directPrices = {200, 200};
        PriceResult directQuote = PriceResult.available(new int[]{ac.id(), later.id()}, directPrices);
        directPrices[0] = 5000;
        Answer complete = fares.settle(Map.of(ab.priceKey(), available, ac.priceKey(), directQuote,
                bc.priceKey(), PriceResult.available(new int[]{bc.id()}, new int[]{250})));
        equal(Answer.RouteResult.priced(400), complete.routes().getFirst());
        equal(List.of(1, 2, 0), complete.top());

        equal(Answer.RouteResult.UNPRICED, fares.settle(Map.of(ab.priceKey(), available)).routes().getFirst());
        equal(Answer.RouteResult.NO_SEATS, fares.settle(Map.of(ab.priceKey(), soldOut)).routes().getFirst());
        Answer missingThenSoldOut = fares.settle(Map.of(ab.priceKey(), PriceResult.TIMEOUT, bc.priceKey(), soldOut));
        equal(Answer.RouteResult.NO_SEATS, missingThenSoldOut.routes().getFirst());
        equal(List.of(), missingThenSoldOut.top());
    }

    private static void overlappingSearchesShareAnAirlineLimit() throws Exception {
        Flight flight = new Flight(1, "SU", "AAA", "BBB", 100, 130, 1000);
        List<Search.Route> routes = List.of(new Search.Route(List.of(flight)), new Search.Route(List.of(flight)));
        Map<String, Integer> limits = Map.of("SU", 1);
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch firstInFlight = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AirlineFareGateway gateway = (key, searchId, timeout) -> {
            equal(1L, searchId);
            if (calls.incrementAndGet() == 1) return PriceResult.ERR;
            firstInFlight.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("test did not release first search");
            return PriceResult.available(new int[]{flight.id()}, new int[]{120});
        };
        try (PricingService pricing = new PricingService(gateway, limits, Executors.newFixedThreadPool(2),
                Duration.ofMillis(5), new PricingMetrics(false, limits.keySet()))) {
            Search first = new Search(1, "AAA", "BBB", 0, routes, System.nanoTime() + TimeUnit.SECONDS.toNanos(5));
            CompletableFuture<Answer> active = pricing.search(first);
            try {
                equal(true, firstInFlight.await(3, TimeUnit.SECONDS));
                Search second = new Search(2, "AAA", "BBB", 0, routes, System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(75));
                Answer expired = pricing.search(second).get(3, TimeUnit.SECONDS);
                equal(List.of(Answer.RouteResult.UNPRICED, Answer.RouteResult.UNPRICED), expired.routes());
                equal(2, calls.get());
            } finally {
                release.countDown();
            }
            equal(List.of(0, 1), active.get(3, TimeUnit.SECONDS).top());
        }
    }

    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) throw new AssertionError("expected " + expected + ", got " + actual);
    }
}
