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

    public static final class ConsumeBatchStats {
        public final int taken;
        public final int acked;
        public final int requeued;
        public final int dropped;

        public ConsumeBatchStats(int taken, int acked, int requeued, int dropped) {
            this.taken = taken;
            this.acked = acked;
            this.requeued = requeued;
            this.dropped = dropped;
        }

        public static ConsumeBatchStats empty() {
            return new ConsumeBatchStats(0, 0, 0, 0);
        }
    }

    @FunctionalInterface
    public interface TaskProcessor {
        AckDecision process(RssItem item);
    }

    private static final class TaskDelivery {
        private final RssItem item;
        private final long deliveryTag;

        private TaskDelivery(RssItem item, long deliveryTag) {
            this.item = item;
            this.deliveryTag = deliveryTag;
        }
    }

    private static final class AckAction {
        private final long deliveryTag;
        private final AckDecision decision;

        private AckAction(long deliveryTag, AckDecision decision) {
            this.deliveryTag = deliveryTag;
            this.decision = decision;
        }
    }

    public void publishTask(RssItem item) throws IOException, TimeoutException {
        publish(TASK_QUEUE_NAME, serializeTask(item));
    }

    public void publishResult(RssItem item) throws IOException, TimeoutException {
        publish(RESULT_QUEUE_NAME, serializeResult(item));
    }

    public ConsumeBatchStats consumeTasksBatch(
            int maxCount,
            int workerThreads,
            TaskProcessor processor
    ) throws IOException, TimeoutException {
        return consumeBatch(TASK_QUEUE_NAME, maxCount, workerThreads, processor);
    }

    public ConsumeBatchStats consumeResultsBatch(
            int maxCount,
            int workerThreads,
            TaskProcessor processor
    ) throws IOException, TimeoutException {
        return consumeBatch(RESULT_QUEUE_NAME, maxCount, workerThreads, processor);
    }

    private ConsumeBatchStats consumeBatch(
            String queueName,
            int maxCount,
            int workerThreads,
            TaskProcessor processor
    ) throws IOException, TimeoutException {
        ConnectionFactory factory = buildFactoryFromEnv();
        try (Connection connection = factory.newConnection();
             Channel channel = connection.createChannel()) {
            declareQueues(channel);

            ConcurrentLinkedQueue<TaskDelivery> deliveries = new ConcurrentLinkedQueue<>();
            for (int i = 0; i < maxCount; i++) {
                GetResponse response = channel.basicGet(queueName, false);
                if (response == null) {
                    break;
                }
                String payload = new String(response.getBody(), StandardCharsets.UTF_8);
                RssItem item = deserialize(payload);
                deliveries.add(new TaskDelivery(item, response.getEnvelope().getDeliveryTag()));
            }

            if (deliveries.isEmpty()) {
                return ConsumeBatchStats.empty();
            }

            ConcurrentLinkedQueue<AckAction> ackActions = new ConcurrentLinkedQueue<>();
            AtomicInteger acked = new AtomicInteger();
            AtomicInteger requeued = new AtomicInteger();
            AtomicInteger dropped = new AtomicInteger();

            int poolSize = Math.max(1, workerThreads);
            ExecutorService workers = Executors.newFixedThreadPool(poolSize);
            for (int i = 0; i < poolSize; i++) {
                workers.submit(() -> drainDeliveries(deliveries, processor, ackActions, acked, requeued, dropped));
            }
            workers.shutdown();
            try {
                workers.awaitTermination(10, TimeUnit.MINUTES);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            applyAckActions(channel, ackActions);
            int taken = acked.get() + requeued.get() + dropped.get();
            return new ConsumeBatchStats(taken, acked.get(), requeued.get(), dropped.get());
        }
    }

    private static void drainDeliveries(
            ConcurrentLinkedQueue<TaskDelivery> deliveries,
            TaskProcessor processor,
            ConcurrentLinkedQueue<AckAction> ackActions,
            AtomicInteger acked,
            AtomicInteger requeued,
            AtomicInteger dropped
    ) {
        TaskDelivery delivery;
        while ((delivery = deliveries.poll()) != null) {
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
    }

    private static void applyAckActions(Channel channel, ConcurrentLinkedQueue<AckAction> ackActions) throws IOException {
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
        factory.setHost(EnvSettings.get("RABBITMQ_HOST", "localhost"));
        factory.setPort(Integer.parseInt(EnvSettings.get("RABBITMQ_PORT", "5672")));
        factory.setUsername(EnvSettings.get("RABBITMQ_USER", "guest"));
        factory.setPassword(EnvSettings.get("RABBITMQ_PASSWORD", "guest"));
        factory.setVirtualHost(EnvSettings.get("RABBITMQ_VHOST", "/"));
        return factory;
    }

    private static String serializeTask(RssItem item) {
        StringBuilder sb = new StringBuilder(512);
        appendField(sb, "id", item.id());
        appendField(sb, "title", item.title());
        appendField(sb, "link", item.link());
        appendField(sb, "pubDate", item.pubDate());
        appendField(sb, "author", item.author());
        return sb.toString();
    }

    private static String serializeResult(RssItem item) {
        StringBuilder sb = new StringBuilder(2048);
        appendField(sb, "id", item.id());
        appendField(sb, "title", item.title());
        appendField(sb, "link", item.link());
        appendField(sb, "pubDate", item.pubDate());
        appendField(sb, "author", item.author());
        appendField(sb, "fullText", item.fullText());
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
        for (String line : payload.split("\\R")) {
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
        return value
                .replace("\\", "\\\\")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("=", "\\=");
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
