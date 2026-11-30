package lab3.pricing.model;

import lab3.Answer;
import lab3.Flight;
import lab3.PriceKey;
import lab3.PriceResult;
import lab3.Search;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Candidate itineraries and the distinct airline quotes needed for this particular search. */
public final class FareSearch {
    private final Search search;
    private final List<PriceKey> requiredQuotes;

    public FareSearch(Search search) {
        this.search = search;
        Set<PriceKey> keys = new LinkedHashSet<>();
        for (Search.Route route : search.routes()) {
            for (Flight flight : route.flights()) keys.add(flight.priceKey());
        }
        requiredQuotes = List.copyOf(keys);
    }

    public List<PriceKey> requiredQuotes() { return requiredQuotes; }

    public Answer settle(Map<PriceKey, PriceResult> quotes) {
        List<Answer.RouteResult> routes = new ArrayList<>(search.routes().size());
        for (Search.Route route : search.routes()) routes.add(price(route, quotes));
        return Answer.of(search, routes);
    }

    private static Answer.RouteResult price(Search.Route route, Map<PriceKey, PriceResult> quotes) {
        int total = 0;
        boolean complete = true;
        for (Flight flight : route.flights()) {
            PriceResult quote = quotes.get(flight.priceKey());
            if (quote == null || !quote.ok()) {
                complete = false;
                continue;
            }
            int fare = quote.priceOf(flight.id());
            if (fare < 0) return Answer.RouteResult.NO_SEATS;
            total += fare;
        }
        return complete ? Answer.RouteResult.priced(total) : Answer.RouteResult.UNPRICED;
    }
}
