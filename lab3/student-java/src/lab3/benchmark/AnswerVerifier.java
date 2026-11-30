package lab3.benchmark;

import lab3.Answer;
import lab3.Flight;
import lab3.Pricing;
import lab3.Search;

import java.util.List;

final class AnswerVerifier {
    private AnswerVerifier() {}

    /** An OK answer the mock sent less than this before it got DONE may not have reached the aggregator in time. */
    static final long IN_TRANSIT_MS = 20;

    /** @return null if the answer is right, otherwise what is wrong */
    static String check(Search s, Answer a, MockControl.Done d) {
        if (a == null || a.routes() == null) return "null answer";
        if (a.routes().size() != s.routes().size()) return "answer has " + a.routes().size() + " routes, search has " + s.routes().size();
        for (int i = 0; i < s.routes().size(); i++) {
            List<Flight> fl = s.routes().get(i).flights();
            Answer.RouteResult r = a.routes().get(i);
            if (r == null) return "route " + i + ": null result";
            boolean allAnswered = true, settledBefore = true, anyNoSeats = false;
            int sum = 0;
            for (Flight f : fl) {
                Long age = d.answeredAgeMs().get(f.priceKey().toString());
                if (age == null) { allAnswered = false; continue; }
                if (age < IN_TRANSIT_MS) settledBefore = false;
                if (Pricing.noSeats(f.id(), s.id())) anyNoSeats = true;
                else sum += Pricing.price(f.id(), s.id(), f.basePrice());
            }
            switch (r.status()) {
                case PRICED -> {
                    if (!allAnswered) return "route " + i + ": PRICED, but the mock did not answer OK for every flight";
                    if (anyNoSeats) return "route " + i + ": PRICED, but a flight has no seats";
                    if (r.price() != sum) return "route " + i + ": price " + r.price() + ", expected " + sum;
                }
                case NO_SEATS -> {
                    if (!anyNoSeats) return "route " + i + ": NO_SEATS, but no answered flight of the route lacks seats";
                }
                case UNPRICED -> {
                    if (allAnswered && settledBefore && !anyNoSeats)
                        return "route " + i + ": UNPRICED, but the mock had answered OK for every flight before the answer";
                    if (allAnswered && settledBefore && anyNoSeats)
                        return "route " + i + ": UNPRICED, but the answers show NO_SEATS";
                }
            }
        }
        Answer expected = Answer.of(s, a.routes());
        if (!expected.top().equals(a.top())) return "top is " + a.top() + ", expected " + expected.top();
        return null;
    }
}
