package lab3;

import lab3.pricing.service.AirlineFareGateway;
import lab3.pricing.tcp.AirlineConnection;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Client of the airline mock. Thread-safe; create one per process and share it.
 *
 * <p>Requests go over a few TCP connections (all requests to one airline over the same one). Each connection
 * has one reader thread that completes the answers. The client does not retry, does not limit and has no deadlines of its own: that is your job.
 *
 * <p>Every request counts against the airline's limit until it is answered or cancelled. A request that is
 * neither answered nor cancelled when the search is done is an <b>orphan</b>.
 */
public final class AirlineClient implements AirlineFareGateway, AutoCloseable {
    private final AirlineConnection[] connections;

    public AirlineClient(String host, int port, int connections) throws IOException {
        if (connections < 1) throw new IllegalArgumentException("positive connection count required");
        this.connections = new AirlineConnection[connections];
        try {
            for (int i = 0; i < connections; i++) this.connections[i] = new AirlineConnection(host, port, i);
        } catch (IOException failure) {
            close();
            throw failure;
        }
    }

    /** localhost:7700, 8 connections. */
    public AirlineClient() throws IOException { this("127.0.0.1", 7700, 8); }

    /**
     * Blocking request. Returns the answer, or {@link PriceResult#TIMEOUT} if none came within {@code timeout};
     * in that case, and on interrupt, the request is cancelled at the airline (CANCEL is sent).
     */
    @Override public PriceResult get(PriceKey key, long searchId, Duration timeout) throws InterruptedException {
        PriceCall call = getAsync(key, searchId);
        try {
            return call.future().get(Math.max(0, timeout.toNanos()), TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            return call.cancel() ? PriceResult.TIMEOUT : call.future().getNow(PriceResult.TIMEOUT);
        } catch (InterruptedException e) {
            call.cancel();
            throw e;
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        }
    }

    /**
     * Asynchronous request.
     *
     * <p>The future completes on the client's reader thread. Only {@link PriceCall#cancel()} cancels the request
     * at the airline. {@code future().cancel(true)}, {@code orTimeout(...)}, {@code completeOnTimeout(...)}
     * complete the future object only: the airline keeps working on the request, it still counts against the
     * airline's limit, and it becomes an orphan if the search is done before the airline answers.
     */
    public PriceCall getAsync(PriceKey key, long searchId) {
        // One airline always uses the same connection: a CANCEL then reaches the mock before any later request
        // to that airline, so freeing a limit slot right after cancel() is safe.
        AirlineConnection conn = connections[Math.floorMod(key.airline().hashCode(), connections.length)];
        return conn.send(key, searchId);
    }

    @Override public void close() {
        for (AirlineConnection connection : connections) {
            if (connection != null) connection.close();
        }
    }
}
