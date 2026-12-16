import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

final class StudentWorker {
    private interface Level {
        void map(Broker.Chunk chunk, int partitions, Broker broker) throws IOException;

        default void reduce(int partition, Broker broker) throws IOException, InterruptedException {
            sumPartition(partition, broker, key -> true);
        }
    }

    private static Level levelFor(int level) {
        return switch (level) {
            case 1 -> new PerOrderLevel();
            case 2 -> new CombinerLevel();
            case 3 -> new DlqLevel();
            case 4 -> new IdempotentLevel();
            default -> throw new IllegalArgumentException("Неизвестный уровень " + level);
        };
    }

    static int partition(String category, int partitions) {
        return Math.floorMod(category.hashCode(), partitions);
    }

    static void map(Broker.Chunk chunk, int partitions, int level, Broker broker) throws IOException {
        levelFor(level).map(chunk, partitions, broker);
        broker.ack(chunk.tag());
    }

    static void reduce(int partition, int level, Broker broker) throws IOException, InterruptedException {
        levelFor(level).reduce(partition, broker);
    }

    private static final class PerOrderLevel implements Level {
        @Override
        public void map(Broker.Chunk chunk, int partitions, Broker broker) throws IOException {
            for (String row : chunk.rows()) {
                Order order = Order.requireValid(row);
                if (order.isPaid()) {
                    String key = URLEncoder.encode(order.id(), StandardCharsets.UTF_8);
                    int partition = partition(order.category(), partitions);
                    broker.append(partition, key, order.category(), order.amount());
                }
            }
        }
    }

    private static final class CombinerLevel implements Level {
        @Override
        public void map(Broker.Chunk chunk, int partitions, Broker broker) throws IOException {
            combine(chunk, partitions, broker, Order::requireValid);
        }
    }

    private static final class DlqLevel implements Level {
        @Override
        public void map(Broker.Chunk chunk, int partitions, Broker broker) throws IOException {
            combine(chunk, partitions, broker, row -> {
                Order order = Order.parse(row);
                if (order == null) {
                    broker.dlq(row);
                }
                return order;
            });
        }
    }

    private static final class IdempotentLevel implements Level {
        @Override
        public void map(Broker.Chunk chunk, int partitions, Broker broker) throws IOException {
            new DlqLevel().map(chunk, partitions, broker);
        }

        @Override
        public void reduce(int partition, Broker broker) throws IOException, InterruptedException {
            Set<String> seen = new HashSet<>();
            sumPartition(partition, broker, seen::add);
        }
    }

    private record Order(String id, String category, long amount, String status) {
        boolean isPaid() {
            return status.equals("PAID");
        }

        static Order requireValid(String row) {
            Order order = parse(row);
            if (order == null) {
                throw new IllegalArgumentException("Некорректный заказ в чистой выборке: " + row);
            }
            return order;
        }

        static Order parse(String row) {
            String[] fields = row.split(",", -1);
            if (fields.length != 4 || fields[0].isBlank() || fields[1].isBlank()) {
                return null;
            }
            String status = fields[3];
            if (!status.equals("PAID") && !status.equals("PENDING") && !status.equals("CANCELLED")) {
                return null;
            }
            String amount = fields[2];
            if (amount.isEmpty() || !amount.chars().allMatch(c -> c >= '0' && c <= '9')) {
                return null;
            }
            try {
                return new Order(fields[0], fields[1], Long.parseLong(amount), status);
            } catch (NumberFormatException overflow) {
                return null;
            }
        }
    }

    @FunctionalInterface
    private interface OrderReader {
        Order read(String row) throws IOException;
    }

    private static void combine(Broker.Chunk chunk, int partitions, Broker broker, OrderReader reader)
            throws IOException {
        Map<String, Long> totals = new HashMap<>();
        for (String row : chunk.rows()) {
            Order order = reader.read(row);
            if (order != null && order.isPaid()) {
                totals.merge(order.category(), order.amount(), Long::sum);
            }
        }
        for (Map.Entry<String, Long> entry : totals.entrySet()) {
            String category = entry.getKey();
            broker.append(partition(category, partitions), chunk.id() + ":" + category, category, entry.getValue());
        }
    }

    private static void sumPartition(int partition, Broker broker, Predicate<String> acceptKey)
            throws IOException, InterruptedException {
        Map<String, Long> totals = new HashMap<>();
        int offset = broker.offset(partition);
        while (true) {
            Broker.Batch batch = broker.read(partition, offset, 64);
            if (batch.state() == Broker.State.EOF) {
                break;
            }
            if (batch.state() == Broker.State.WAIT) {
                Thread.sleep(5);
                continue;
            }
            for (Broker.Record record : batch.records()) {
                if (acceptKey.test(record.key())) {
                    totals.merge(record.category(), record.value(), Long::sum);
                }
                offset = record.offset() + 1;
            }
            broker.commit(partition, offset);
        }
        for (Map.Entry<String, Long> entry : totals.entrySet()) {
            if (entry.getValue() != 0) {
                broker.result(partition, entry.getKey(), entry.getValue());
            }
        }
    }
}
