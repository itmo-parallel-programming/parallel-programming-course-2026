package lab3.benchmark;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.*;

final class MockControl implements Closeable {
    record Done(long orphans, Map<String, Long> answeredAgeMs) {}

    final Socket sock;
    final Writer out;
    final ConcurrentHashMap<Long, CompletableFuture<Done>> dones = new ConcurrentHashMap<>();
    final LinkedBlockingQueue<String> replies = new LinkedBlockingQueue<>();

    MockControl(String host, int port) throws IOException {
        sock = new Socket();
        sock.setTcpNoDelay(true);
        try {
            sock.connect(new InetSocketAddress(host, port));
        } catch (IOException e) {
            throw new IOException("cannot connect to the airline mock at " + host + ":" + port + " (is ./run-mock.sh running?)", e);
        }
        out = new BufferedWriter(new OutputStreamWriter(sock.getOutputStream(), StandardCharsets.US_ASCII));
        Thread t = new Thread(this::readLoop, "harness-control");
        t.setDaemon(true);
        t.start();
    }

    void write(String line) {
        try {
            synchronized (out) { out.write(line); out.write('\n'); out.flush(); }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    CompletableFuture<Done> done(long searchId) {
        CompletableFuture<Done> f = new CompletableFuture<>();
        dones.put(searchId, f);
        write("DONE " + searchId);
        return f.orTimeout(5, TimeUnit.SECONDS);
    }

    String stats() {
        write("STATS");
        return reply();
    }

    void reset() {
        write("RESET");
        reply();
    }

    String reply() {
        try {
            String r = replies.poll(5, TimeUnit.SECONDS);
            if (r == null) throw new IllegalStateException("mock did not reply");
            return r;
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    void readLoop() {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.US_ASCII), 1 << 16)) {
            String line;
            while ((line = in.readLine()) != null) {
                if (!line.startsWith("DONE ")) { replies.add(line); continue; }
                String[] p = line.split(" ");
                Map<String, Long> ages = new HashMap<>();
                for (int i = 3; i < p.length; i++) {
                    int at = p[i].indexOf('@');
                    ages.put(p[i].substring(0, at), Long.parseLong(p[i].substring(at + 1)));
                }
                CompletableFuture<Done> f = dones.remove(Long.parseLong(p[1]));
                if (f != null) f.complete(new Done(Long.parseLong(p[2]), ages));
            }
        } catch (IOException ignored) {
        }
    }

    @Override public void close() throws IOException {
        sock.close();
    }
}
