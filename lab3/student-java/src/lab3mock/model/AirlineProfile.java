package lab3mock.model;

import java.util.random.RandomGenerator;

public record AirlineProfile(String code, int limit, double medianMs, double sigma,
                             double tailProbability, int tailMs, double errorProbability) {
    public record ReplyPlan(boolean error, long delayMicros) {}

    public ReplyPlan nextReply(RandomGenerator random) {
        if (random.nextDouble() < errorProbability) {
            return new ReplyPlan(true, (long) ((5 + random.nextDouble() * 10) * 1000));
        }
        double delayMs = random.nextDouble() < tailProbability
                ? tailMs : medianMs * Math.exp(sigma * random.nextGaussian());
        return new ReplyPlan(false, (long) (delayMs * 1000));
    }
}
