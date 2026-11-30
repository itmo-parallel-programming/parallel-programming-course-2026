package lab3;

import lab3mock.Mock;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Main {
    private static final String MENU = """
            Этап 1 — маршруты
              1  sequential   Последовательный поиск
              2  fixed        Фиксированный пул
              3  forkjoin     Fork/Join
              4  bench        Замеры всех трёх реализаций (CSV)
            Этап 2 — цены
              5  blocking     Пул платформенных потоков
              6  virtual      Виртуальные потоки
              7  mock         Отдельный сервер авиакомпаний
            Введите номер или имя задачи. Параметры можно дописать в той же строке.
            Например, 3 --threads 4 --threshold 2 или 5 --rate 50 --opt pool=128""";

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.err.println(MENU);
            String line = new BufferedReader(new InputStreamReader(System.in)).readLine();
            if (line == null || line.isBlank()) return;
            args = line.strip().split("\\s+");
        }

        List<String> options = new ArrayList<>(Arrays.asList(args).subList(1, args.length));
        Path data = dataDirectory(options);
        switch (args[0]) {
            case "1", "sequential" -> Stage1.main(withOptions(options, "--data", data.toString(), "--mode", "sequential"));
            case "2", "fixed" -> Stage1.main(withOptions(options, "--data", data.toString(), "--mode", "fixed"));
            case "3", "forkjoin" -> Stage1.main(withOptions(options, "--data", data.toString(), "--mode", "forkjoin"));
            case "4", "bench" -> {
                if (!options.isEmpty()) throw new IllegalArgumentException("Для bench доступен только --data");
                RouteBenchmark.run(data);
            }
            case "5", "blocking" -> prices(data, "blocking", options);
            case "6", "virtual" -> prices(data, "virtual", options);
            case "7", "mock" -> Mock.main(withOptions(options,
                    "--schedule", data.resolve("schedule.bin").toString(),
                    "--airlines", data.resolve("airlines.conf").toString()));
            case "--help" -> System.out.println(MENU);
            default -> throw new IllegalArgumentException("Неизвестная задача: " + args[0] + "\n" + MENU);
        }
    }

    private static Path dataDirectory(List<String> options) {
        int i = options.indexOf("--data");
        if (i >= 0) {
            options.remove(i);
            if (i == options.size()) throw new IllegalArgumentException("Укажите каталог после --data");
            return Path.of(options.remove(i));
        }
        for (String dir : List.of("data", "../data", "lab3/data")) {
            if (Files.isRegularFile(Path.of(dir, "queries.txt"))) return Path.of(dir);
        }
        return Path.of("../data");
    }

    private static String[] withOptions(List<String> options, String... defaults) {
        List<String> args = new ArrayList<>(List.of(defaults));
        args.addAll(options);
        return args.toArray(String[]::new);
    }

    private static void prices(Path data, String mode, List<String> options) throws Exception {
        String[] args = withOptions(options, "--data", data.toString(), "--rate", "25", "--opt", "mode=" + mode);
        if (options.contains("--host") || options.contains("--port")) {
            Harness.main(args);
            return;
        }

        // Keep the mock's threads and heap out of the measured harness process.
        Process mock = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx3g", "-cp", System.getProperty("java.class.path"), Mock.class.getName(),
                "--schedule", data.resolve("schedule.bin").toString(),
                "--airlines", data.resolve("airlines.conf").toString(), "--port", "0")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        Thread stopMock = new Thread(mock::destroy, "stop-airline-mock");
        Runtime.getRuntime().addShutdownHook(stopMock);
        try (BufferedReader output = mock.inputReader()) {
            String port = output.readLine();
            if (port == null) throw new IOException("Мок завершился до открытия порта");
            Harness.main(withOptions(List.of(args), "--port", port));
        } finally {
            mock.destroy();
            mock.waitFor();
            Runtime.getRuntime().removeShutdownHook(stopMock);
        }
    }
}
