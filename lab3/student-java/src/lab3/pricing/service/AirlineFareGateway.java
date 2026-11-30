package lab3.pricing.service;

import lab3.PriceKey;
import lab3.PriceResult;

import java.time.Duration;

@FunctionalInterface
public interface AirlineFareGateway {
    /** On timeout or interruption the airline request must be cancelled before the slot is reused. */
    PriceResult get(PriceKey key, long searchId, Duration timeout) throws InterruptedException;
}
