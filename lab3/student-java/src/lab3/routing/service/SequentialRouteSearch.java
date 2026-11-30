package lab3.routing.service;

import lab3.routing.model.RouteMatches;
import lab3.routing.model.RouteQuery;

final class SequentialRouteSearch extends RouteSearch {
    SequentialRouteSearch(RouteIndex index) { super(index); }

    @Override RouteMatches execute(RouteQuery query, int begin, int end, Work work) {
        return scan(query, begin, end, work);
    }

    @Override public void close() {}
}
