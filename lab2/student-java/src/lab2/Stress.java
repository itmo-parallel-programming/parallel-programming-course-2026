package lab2;

import java.util.Locale;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.locks.ReentrantLock;

/** Stage 0: withdraw V1 or V2 with real threads and a real lock, no scheduler.
 *  stress <runs> [none|yield|sleep] [v1|v2]  — what to put into window(), which version. */
public final class Stress {
    static int balance;
    static final ReentrantLock mu = new ReentrantLock();

    static void window(String window) throws InterruptedException {
        switch (window) { case "yield" -> Thread.yield(); case "sleep" -> Thread.sleep(1); default -> { } }
    }

    static boolean withdraw(int amt, String window, boolean v2) throws InterruptedException {
        if (v2) {
            mu.lock();
            try { if (balance < amt) return false; window(window); balance -= amt; return true; }
            finally { mu.unlock(); }
        }
        mu.lock(); boolean ok = balance >= amt; mu.unlock();
        window(window);
        if (ok) { mu.lock(); balance -= amt; mu.unlock(); }
        return ok;
    }

    static void run(int runs, String window, boolean v2) throws Exception {
        CyclicBarrier start = new CyclicBarrier(3), end = new CyclicBarrier(3);
        Runnable body = () -> {
            try { for (int i = 0; i < runs; i++) { start.await(); withdraw(100, window, v2); end.await(); } }
            catch (Exception e) { throw new RuntimeException(e); }
        };
        Thread first = Thread.ofPlatform().start(body);
        Thread second = Thread.ofPlatform().start(body);
        int bad = 0;
        for (int i = 0; i < runs; i++) {
            balance = 100;
            start.await();                        // both threads start withdraw together
            end.await();                          // both withdraws finished
            if (balance < 0) bad++;
        }
        first.join();
        second.join();
        System.out.printf(Locale.ROOT, "stress %s, window=%s: %d runs, %d overdrafts (%.2f%%)%n", v2 ? "V2" : "V1", window, runs, bad, 100.0 * bad / runs);
    }
}
