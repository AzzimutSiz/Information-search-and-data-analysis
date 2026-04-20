package rsscrawler;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.GetResponse;
import com.rabbitmq.client.MessageProperties;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

public class RabbitMqBridge {

    public static final String TASK_QUEUE_NAME = "rss.tasks";
    public static final String RESULT_QUEUE_NAME = "rss.results";

    public enum AckDecision {
        ACK,
        NACK_REQUEUE,
        NACK_DROP
    }

    public static class ConsumeBatchStats {
        private final int taken;
        private final int acked;
        private final int requeued;
        private final int dropped;

        public ConsumeBatchStats(int taken, int acked, int requeued, int dropped) {
            this.taken = taken;
            this.acked = acked;
            this.requeued = requeued;
            this.dropped = dropped;
        }

        public int taken() {
            return taken;
        }

        public int acked() {
            return acked;
        }

        public int requeued() {
            return requeued;
        }

        public int dropped() {
            return dropped;
        }
    }

    private static class TaskDelivery {
        private final RssItem item;
        private final long deliveryTag;

        private TaskDelivery(RssItem item, long deliveryTag) {
            this.item = item;
            this.deliveryTag = deliveryTag;
        }
    }

    private static class AckAction {
        private final long deliveryTag;
        private final AckDecision decision;

        private AckAction(long deliveryTag, AckDecision decision) {
            this.deliveryTag = deliveryTag;
            this.decision = decision;
        }
    }

    @FunctionalInterface
    public interface TaskProcessor {
        AckDecision process(RssItem item);
    }

    public void publishTask(RssItem item) throws IOException, TimeoutException {
        publish(TASK_QUEUE_NAME, serialize(item, false));
    }

    public void publishResult(RssItem item) throws IOException, TimeoutException {
        publish(RESULT_QUEUE_NAME, serialize(item, true));
    }

    public ConsumeBatchStats consumeBatchConcurrentlyWithAck(
            int maxCount,
            int workerThreads,
            TaskProcessor processor
    ) throws IOException, TimeoutException {
        ConnectionFactory factory = buildFactoryFromEnv();
        try (Connection connection = factory.newConnection();
             Channel channel = connection.createChannel()) {
            declareQueues(channel);

            ConcurrentLinkedQueue<TaskDelivery> taskQueue = new ConcurrentLinkedQueue<>();
            for (int i = 0; i < maxCount; i++) {
                GetResponse response = channel.basicGet(TASK_QUEUE_NAME, false);
                if (response == null) {
                    break;
                }
                String payload = new String(response.getBody(), StandardCharsets.UTF_8);
                RssItem item = deserialize(payload);
                taskQueue.add(new TaskDelivery(item, response.getEnvelope().getDeliveryTag()));
            }

            if (taskQueue.isEmpty()) {
                return new ConsumeBatchStats(0, 0, 0, 0);
            }

            ConcurrentLinkedQueue<AckAction> ackActions = new ConcurrentLinkedQueue<>();
            AtomicInteger acked = new AtomicInteger();
            AtomicInteger requeued = new AtomicInteger();
            AtomicInteger dropped = new AtomicInteger();

            ExecutorService workers = Executors.newFixedThreadPool(Math.max(1, workerThreads));
            for (int i = 0; i < Math.max(1, workerThreads); i++) {
                workers.submit(() -> {
                    TaskDelivery delivery;
                    while ((delivery = taskQueue.poll()) != null) {
                        AckDecision decision;
                        try {
                            decision = processor.process(delivery.item);
                        } catch (RuntimeException e) {
                            decision = AckDecision.NACK_REQUEUE;
                        }
                        ackActions.add(new AckAction(delivery.deliveryTag, decision));
                        if (decision == AckDecision.ACK) {
                            acked.incrementAndGet();
                        } else if (decision == AckDecision.NACK_DROP) {
                            dropped.incrementAndGet();
                        } else {
                            requeued.incrementAndGet();
                        }
                    }
                });
            }
            workers.shutdown();
            try {
                workers.awaitTermination(10, TimeUnit.MINUTES);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            AckAction action;
            while ((action = ackActions.poll()) != null) {
                if (action.decision == AckDecision.ACK) {
                    channel.basicAck(action.deliveryTag, false);
                } else if (action.decision == AckDecision.NACK_DROP) {
                    channel.basicNack(action.deliveryTag, false, false);
                } else {
                    channel.basicNack(action.deliveryTag, false, true);
                }
            }
            int taken = acked.get() + requeued.get() + dropped.get();
            return new ConsumeBatchStats(taken, acked.get(), requeued.get(), dropped.get());
        }
    }

    private void publish(String queueName, String payload) throws IOException, TimeoutException {
        ConnectionFactory factory = buildFactoryFromEnv();
        try (Connection connection = factory.newConnection();
             Channel channel = connection.createChannel()) {
            declareQueues(channel);
            channel.basicPublish(
                    "",
                    queueName,
                    MessageProperties.PERSISTENT_TEXT_PLAIN,
                    payload.getBytes(StandardCharsets.UTF_8)
            );
        }
    }

    private static void declareQueues(Channel channel) throws IOException {
        channel.queueDeclare(TASK_QUEUE_NAME, true, false, false, null);
        channel.queueDeclare(RESULT_QUEUE_NAME, true, false, false, null);
    }

    private static ConnectionFactory buildFactoryFromEnv() {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(readEnvOrDefault("RABBITMQ_HOST", "localhost"));
        factory.setPort(Integer.parseInt(readEnvOrDefault("RABBITMQ_PORT", "5672")));
        factory.setUsername(readEnvOrDefault("RABBITMQ_USER", "guest"));
        factory.setPassword(readEnvOrDefault("RABBITMQ_PASSWORD", "guest"));
        factory.setVirtualHost(readEnvOrDefault("RABBITMQ_VHOST", "/"));
        return factory;
    }

    private static String readEnvOrDefault(String key, String defaultValue) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return value.trim();
    }

    private static String serialize(RssItem item, boolean includeFullText) {
        StringBuilder sb = new StringBuilder(512);
        appendField(sb, "id", item.id());
        appendField(sb, "title", item.title());
        appendField(sb, "link", item.link());
        appendField(sb, "pubDate", item.pubDate());
        appendField(sb, "author", item.author());
        if (includeFullText) {
            appendField(sb, "fullText", item.fullText());
        }
        return sb.toString();
    }

    private static void appendField(StringBuilder sb, String key, String value) {
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(key).append('=').append(escape(value));
    }

    private static RssItem deserialize(String payload) {
        Map<String, String> fields = new HashMap<>();
        String[] lines = payload.split("\\R");
        for (String line : lines) {
            int idx = line.indexOf('=');
            if (idx <= 0) {
                continue;
            }
            String key = line.substring(0, idx);
            String value = unescape(line.substring(idx + 1));
            fields.put(key, value);
        }
        return new RssItem(
                fields.get("id"),
                fields.get("title"),
                fields.get("link"),
                fields.get("pubDate"),
                fields.get("author"),
                fields.get("fullText")
        );
    }

    private static String escape(String value) {
        if (value == null) {
            return "\\N";
        }
        String escaped = value
                .replace("\\", "\\\\")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("=", "\\=");
        return escaped;
    }

    private static String unescape(String value) {
        if ("\\N".equals(value)) {
            return null;
        }
        StringBuilder sb = new StringBuilder(value.length());
        boolean escaped = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (escaped) {
                if (c == 'n') {
                    sb.append('\n');
                } else if (c == 'r') {
                    sb.append('\r');
                } else {
                    sb.append(c);
                }
                escaped = false;
                continue;
            }
            if (c == '\\') {
                escaped = true;
            } else {
                sb.append(c);
            }
        }
        if (escaped) {
            sb.append('\\');
        }
        return sb.toString();
    }
}
