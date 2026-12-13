package org.labs;

import org.labs.benchmark.Benchmark;
import org.labs.benchmark.ConsistencyCheck;
import org.labs.collectors.CollectorType;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

public final class Main {

    private static final String MENU = """
            1  benchmark <collector> [threads...] [--seconds N] [--runs N] [--warmup N]
            2  consistency <collector> [--writers N] [--snapshots N] [--repeat N]
            --list-collectors  Имена реализаций по одному на строку
            Коллекторы: %s
            Например: consistency double-buffer --snapshots 1000""".formatted(CollectorType.ids());

    private Main() {
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        if (args.length == 0) {
            System.err.println(MENU);
            System.err.println("Введите команду:");
            String line = new BufferedReader(new InputStreamReader(System.in)).readLine();
            if (line == null || line.isBlank()) return;
            args = line.strip().split("\\s+");
        }
        if (args[0].equals("--help")) {
            System.out.println(MENU);
            return;
        }
        if (args[0].equals("--list-collectors")) {
            for (CollectorType type : CollectorType.values()) {
                System.out.println(type.id());
            }
            return;
        }
        try {
            if (args.length < 2) throw new IllegalArgumentException("Укажите команду и коллектор");
            CollectorType type = CollectorType.byId(args[1]);
            switch (args[0]) {
                case "1", "benchmark" -> benchmark(type, args);
                case "2", "consistency" -> consistency(type, args);
                default -> throw new IllegalArgumentException("Неизвестная команда: " + args[0]);
            }
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.err.println(MENU);
            System.exit(2);
        }
    }

    private static void benchmark(CollectorType type, String[] args) throws InterruptedException {
        Benchmark.Settings defaults = Benchmark.Settings.defaults();
        long warmupMillis = defaults.warmupMillis();
        long runMillis = defaults.runMillis();
        int runs = defaults.runs();
        List<Integer> threads = new ArrayList<>();
        for (int i = 2; i < args.length; i++) {
            switch (args[i]) {
                case "--warmup" -> warmupMillis = millis(valueAfter(args, i++));
                case "--seconds" -> runMillis = millis(valueAfter(args, i++));
                case "--runs" -> runs = Integer.parseInt(valueAfter(args, i++));
                default -> threads.add(Integer.parseInt(args[i]));
            }
        }
        if (runs < 1 || threads.stream().anyMatch(t -> t < 1)) {
            throw new IllegalArgumentException("Число потоков и число прогонов должны быть положительными");
        }
        Benchmark.run(type, threads, new Benchmark.Settings(warmupMillis, runMillis, runs));
    }

    private static void consistency(CollectorType type, String[] args) throws InterruptedException {
        int writers = ConsistencyCheck.DEFAULT_WRITERS;
        int snapshots = ConsistencyCheck.DEFAULT_SNAPSHOTS;
        int repeat = 1;
        for (int i = 2; i < args.length; i++) {
            switch (args[i]) {
                case "--writers" -> writers = Integer.parseInt(valueAfter(args, i++));
                case "--snapshots" -> snapshots = Integer.parseInt(valueAfter(args, i++));
                case "--repeat" -> repeat = Integer.parseInt(valueAfter(args, i++));
                default -> throw new IllegalArgumentException("Неизвестный аргумент: " + args[i]);
            }
        }
        if (writers < 1 || snapshots < 0 || repeat < 1) {
            throw new IllegalArgumentException("Требуется хотя бы один писатель и прогон, число снимков должно быть ≥ 0");
        }
        ConsistencyCheck.run(type, writers, snapshots, repeat);
    }

    private static String valueAfter(String[] args, int i) {
        if (i + 1 == args.length) throw new IllegalArgumentException("Укажите значение для " + args[i]);
        return args[i + 1];
    }

    private static long millis(String seconds) {
        double value = Double.parseDouble(seconds);
        if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Некорректное время: " + seconds);
        return (long) (value * 1000);
    }
}
