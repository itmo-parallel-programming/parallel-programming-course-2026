package lab3.launcher;

import lab3mock.Mock;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Path;

/** Owns the child JVM and the OS-assigned port for a single pricing run. */
public final class LocalAirlineServer implements AutoCloseable {
    private final int port;
    private final Process process;
    private final Thread shutdown;

    private LocalAirlineServer(int port, Process process, Thread shutdown) {
        this.port = port;
        this.process = process;
        this.shutdown = shutdown;
    }

    public static LocalAirlineServer start(Path data) throws IOException {
        Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx3g", "-cp", System.getProperty("java.class.path"), Mock.class.getName(),
                "--schedule", data.resolve("schedule.bin").toString(),
                "--airlines", data.resolve("airlines.conf").toString(), "--port", "0")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        Thread shutdown = new Thread(process::destroy, "stop-airline-mock");
        try {
            Runtime.getRuntime().addShutdownHook(shutdown);
            try (BufferedReader output = process.inputReader()) {
                String line = output.readLine();
                if (line == null) throw new IOException("Мок завершился до открытия порта");
                return new LocalAirlineServer(Integer.parseInt(line), process, shutdown);
            }
        } catch (IOException | RuntimeException failure) {
            process.destroy();
            removeHook(shutdown);
            throw failure;
        }
    }

    public int port() { return port; }

    @Override public void close() {
        process.destroy();
        try {
            process.waitFor();
        } catch (InterruptedException interrupted) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        } finally {
            removeHook(shutdown);
        }
    }

    private static void removeHook(Thread shutdown) {
        try {
            Runtime.getRuntime().removeShutdownHook(shutdown);
        } catch (IllegalStateException shuttingDown) {
            // The JVM has already started the hook.
        }
    }
}
