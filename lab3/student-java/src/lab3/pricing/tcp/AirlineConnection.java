package lab3.pricing.tcp;

import lab3.PriceCall;
import lab3.PriceKey;
import lab3.PriceResult;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** Multiplexes PRICE and CANCEL on one ordered connection to the airline mock. */
public final class AirlineConnection implements AutoCloseable {
    private final Socket sock;
    private final Writer out;
    private final ConcurrentHashMap<Long, Call> calls = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();

    public AirlineConnection(String host, int port, int n) throws IOException {
        sock = new Socket();
        try {
            sock.setTcpNoDelay(true);
            sock.connect(new InetSocketAddress(host, port));
            out = new BufferedWriter(new OutputStreamWriter(sock.getOutputStream(), StandardCharsets.US_ASCII), 1 << 16);
        } catch (IOException failure) {
            sock.close();
            throw failure;
        }
        Thread reader = new Thread(this::readLoop, "airline-client-reader-" + n);
        reader.setDaemon(true);
        reader.start();
    }

    public PriceCall send(PriceKey k, long searchId) {
        long id = ids.incrementAndGet();
        Call c = new Call(this, id);
        calls.put(id, c);
        try {
            write("PRICE " + id + " " + searchId + " " + k.airline() + " " + k.from() + " " + k.to() + " " + k.day());
            return c;
        } catch (UncheckedIOException failure) {
            calls.remove(id);
            throw failure;
        }
    }

    private void write(String line) {
        try {
            synchronized (out) {
                out.write(line);
                out.write('\n');
                out.flush();
            }
        } catch (IOException e) {
            throw new UncheckedIOException("airline mock connection lost", e);
        }
    }

    private void readLoop() {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.US_ASCII), 1 << 16)) {
            String line;
            while ((line = in.readLine()) != null) {
                int sp = line.indexOf(' ');
                long id = Long.parseLong(line, 0, sp, 10);
                Call c = calls.remove(id);
                if (c == null) continue;   // cancelled meanwhile
                c.future.complete(parse(line, sp + 1));
            }
        } catch (IOException ignored) {
        } finally {
            for (Call c : calls.values()) c.future.completeExceptionally(new IOException("airline mock connection closed"));
        }
    }

    private static PriceResult parse(String line, int p) {
        if (line.startsWith("ERR", p)) return PriceResult.ERR;
        if (line.startsWith("LIMIT", p)) return PriceResult.LIMIT;
        p += 2;   // "OK"
        int n = 0;
        for (int i = p; i < line.length(); i++) if (line.charAt(i) == ':') n++;
        int[] ids = new int[n], prices = new int[n];
        int k = 0, i = p;
        while (k < n) {
            i++;   // space
            int colon = line.indexOf(':', i), end = line.indexOf(' ', colon);
            if (end < 0) end = line.length();
            ids[k] = Integer.parseInt(line, i, colon, 10);
            prices[k] = Integer.parseInt(line, colon + 1, end, 10);
            k++;
            i = end;
        }
        return PriceResult.available(ids, prices);
    }

    @Override public void close() {
        try { sock.close(); } catch (IOException ignored) {}
    }

    private static final class Call implements PriceCall {
        final AirlineConnection conn;
        final long reqId;
        final CompletableFuture<PriceResult> future = new CompletableFuture<>();

        Call(AirlineConnection conn, long reqId) { this.conn = conn; this.reqId = reqId; }

        @Override public CompletableFuture<PriceResult> future() { return future; }

        @Override public boolean cancel() {
            if (conn.calls.remove(reqId) == null) return false;   // already answered
            conn.write("CANCEL " + reqId);
            future.completeExceptionally(new CancellationException("request " + reqId + " cancelled"));
            return true;
        }
    }
}
