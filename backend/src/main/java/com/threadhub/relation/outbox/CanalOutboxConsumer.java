package com.threadhub.relation.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.threadhub.common.util.OutboxMessageUtil;
import com.threadhub.relation.event.RelationEvent;
import com.threadhub.relation.processor.RelationEventProcessor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Service;

/**
 * Canal Outbox 消费者。
 * 职责：消费 Canal 桥接写入的 outbox 主题消息，提取 payload 并反序列化为 RelationEvent，交由处理器落库与更新缓存/计数；使用手动位点确保处理成功语义。
 */
@Service
public class CanalOutboxConsumer {
    private final ObjectMapper objectMapper;
    private final RelationEventProcessor processor;

    /**
     * Outbox 消费者构造函数。
     * @param objectMapper JSON 序列化器
     * @param processor 关系事件处理器
     */
    public CanalOutboxConsumer(ObjectMapper objectMapper, RelationEventProcessor processor) {
        this.objectMapper = objectMapper;
        this.processor = processor;
    }

    /**
     * 消费 Canal outbox 消息并转为关系事件处理。
     * 监听 Canal→Kafka 桥接写入的 outbox 主题；使用手动位点提交
     * @param message Kafka 消息内容
     * @param ack 位点确认对象
     */
    @KafkaListener(topics = OutboxTopics.CANAL_OUTBOX, groupId = "relation-outbox-consumer")
    public void onMessage(String message, Acknowledgment ack) throws JsonProcessingException {
        for (JsonNode row : OutboxMessageUtil.extractRows(objectMapper, message)) {
            JsonNode payloadNode = row.get("payload");
            if (payloadNode == null || payloadNode.isNull()) {
                continue;
            }

            // 该主题也包含文章事件，只有关注和取关需要占用关系去重键。
            JsonNode payload = objectMapper.readTree(payloadNode.asText());
            String type = payload.path("type").asText();
            if (!"FollowCreated".equals(type) && !"FollowCanceled".equals(type)) {
                continue;
            }

            // Canal 转发字符串 ID，本地 JDBC 转发数字 ID。旧版 Canal 消息没有外层 id。
            String outboxId = row.path("id").asText(null);
            RelationEvent evt = objectMapper.treeToValue(payload, RelationEvent.class);
            processor.process(outboxId, evt);
        }
        ack.acknowledge();
    }
}
