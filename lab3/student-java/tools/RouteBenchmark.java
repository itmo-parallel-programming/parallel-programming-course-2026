package lab3;

import java.nio.file.Path;

/** Standalone benchmark entry point used by bench-routes.sh. */
public final class RouteBenchmark {
    public static void main(String[] args) throws Exception {
        lab3.benchmark.RouteBenchmark.run(Path.of("../data"));
    }
}
