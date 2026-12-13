package lab2;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Locale;
import java.util.function.Supplier;

/** Единая точка входа для лабораторной. */
public final class Main {
    private record Example(String title, String command) { }

    private static final Example[] STAGES = {
            new Example("Стресс-тест списания", "stress 10000 yield v1"),
            new Example("Шаги первого доступного потока", "withdraw-v0 first log"),
            new Example("Воспроизвести взаимную блокировку", "transfer replay AB log"),
            new Example("Найти овердрафт по seed", "withdraw-v1 randoms 1000"),
            new Example("Перебрать расписания исправленной версии", "withdraw-v2 dfs"),
            new Example("Разрешить одно вытеснение", "withdraw-v1 bounded 1"),
            new Example("Найти потерю записи в двойном буфере", "collector-nostep3-1x1 dfs"),
            new Example("Проверить Store Buffering", "ministress acqrel 2000 10000")
    };

    private static final String USAGE = """
            <target> first | replay <трасса> | random <seed>   (можно добавить log)
            <target> randoms <N> | dfs | bounded <K>
            target: withdraw-v0, withdraw-v1, withdraw-v2, transfer или
                    collector-<nostep3|plain|acqrel|ok>-<писателей>x<вызовов>
            stress <прогонов> [none|yield|sleep] [v1|v2]
            ministress <plain|acqrel|volatile|naive> <раундов> <ячеек>""";

    record Outcome(String trace, String failure, boolean moreRuns) { }

    static Outcome runOnce(Supplier<Targets.Target> factory, Strategy st, boolean log) {
        Scheduler s = new Scheduler();
        Targets.Target t = factory.get();
        s.logging = log;
        t.setup(s);
        st.beginRun();
        s.run(st);
        if (log) s.log.forEach(l -> System.out.println("  " + l));
        String failure = s.deadlock != null ? "DEADLOCK " + s.deadlock : t.check();
        return new Outcome(s.traceString(), failure, st.endRun());
    }

    static void single(Supplier<Targets.Target> f, Strategy st, boolean log) {
        Outcome o = runOnce(f, st, log);
        System.out.println("schedule " + o.trace + " -> " + (o.failure == null ? "ok" : o.failure));
    }

    static void explore(Supplier<Targets.Target> f, Strategy strategy) {
        long t0 = System.nanoTime();
        long explored = 0, fail = 0;
        Outcome first = null;
        Outcome o;
        do {
            o = runOnce(f, strategy, false);
            explored++;
            if (o.failure != null) { fail++; if (first == null) first = o; }
        } while (o.moreRuns);
        double sec = (System.nanoTime() - t0) / 1e9;
        System.out.printf(Locale.ROOT, "explored %d schedules, %d fail  (%.2f s)%n", explored, fail, sec);
        if (first != null) System.out.println("first failing: " + first.trace + " -> " + first.failure);
    }

    static void randoms(Supplier<Targets.Target> f, int count) {
        int fail = 0; long firstSeed = -1;
        for (long seed = 0; seed < count; seed++) {
            Outcome o = runOnce(f, new Strategies.RandomPick(seed), false);
            if (o.failure != null) { fail++; if (firstSeed < 0) firstSeed = seed; }
        }
        System.out.printf(Locale.ROOT, "random: %d seeds, %d fail (%.1f%%)%n", count, fail, 100.0 * fail / count);
        if (firstSeed >= 0) {
            Outcome o = runOnce(f, new Strategies.RandomPick(firstSeed), false);
            System.out.println("first failing seed " + firstSeed + ": " + o.trace + " -> " + o.failure);
            Strategy replay = new Strategies.Replay(o.trace);
            int same = 0;
            for (int i = 0; i < 10; i++) {
                Outcome r = runOnce(f, replay, false);
                if (r.trace.equals(o.trace) && o.failure.equals(r.failure)) same++;
            }
            System.out.println("replay " + o.trace + ": same failure " + same + "/10");
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.out.println("Свой планировщик и где он слепнет");
            for (int i = 0; i < STAGES.length; i++) {
                System.out.printf("  %d  %s — %s%n", i, STAGES[i].title(), STAGES[i].command());
            }
            System.out.println(USAGE);
            System.out.println("Введите номер этапа или команду целиком. Enter — выход.");
            String line = new BufferedReader(new InputStreamReader(System.in)).readLine();
            if (line == null || line.isBlank()) return;
            line = line.strip();
            if (line.matches("[0-9]")) {
                int stage = Integer.parseInt(line);
                require(stage < STAGES.length);
                line = STAGES[stage].command();
            }
            args = line.split("\\s+");
        }
        switch (args[0]) {
            case "--help" -> System.out.println(USAGE);
            case "stress" -> {
                require(args.length >= 2 && args.length <= 4);
                String window = args.length >= 3 ? args[2] : "none";
                String version = args.length == 4 ? args[3] : "v1";
                require(window.matches("none|yield|sleep") && version.matches("v1|v2"));
                Stress.run(positive(args[1]), window, version.equals("v2"));
            }
            case "ministress", "mini-jcstress" -> {
                require(args.length == 4 && args[1].matches("plain|acqrel|volatile|naive"));
                MiniStress.run(args[1], positive(args[2]), positive(args[3]));
            }
            default -> scenario(args);
        }
    }

    private static void scenario(String[] args) {
        require(args.length >= 2);
        Supplier<Targets.Target> f = Targets.byName(args[0]);
        boolean log = args[args.length - 1].equals("log");
        int length = args.length - (log ? 1 : 0);
        switch (args[1]) {
            case "first" -> {
                require(length == 2);
                single(f, new Strategies.FirstAlive(), log);
            }
            case "random" -> {
                require(length == 3);
                single(f, new Strategies.RandomPick(Long.parseLong(args[2])), log);
            }
            case "replay" -> {
                require(length == 3);
                single(f, new Strategies.Replay(args[2]), log);
            }
            case "randoms" -> {
                require(length == 3);
                randoms(f, positive(args[2]));
            }
            case "dfs" -> {
                require(length == 2);
                explore(f, new Strategies.Dfs(Integer.MAX_VALUE));
            }
            case "bounded" -> {
                require(length == 3);
                int bound = Integer.parseInt(args[2]);
                require(bound >= 0);
                explore(f, new Strategies.Dfs(bound));
            }
            default -> throw new IllegalArgumentException("Неизвестная стратегия " + args[1] + "\n" + USAGE);
        }
    }

    private static int positive(String value) {
        int n = Integer.parseInt(value);
        require(n > 0);
        return n;
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Проверьте параметры команды.\n" + USAGE);
    }
}
