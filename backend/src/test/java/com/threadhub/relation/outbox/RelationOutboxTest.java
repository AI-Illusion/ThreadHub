package com.threadhub.relation.outbox;

import com.alibaba.otter.canal.protocol.CanalEntry;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.threadhub.counter.service.UserCounterService;
import com.threadhub.relation.mapper.RelationMapper;
import com.threadhub.relation.service.RelationPageCache;
import com.threadhub.relation.processor.RelationEventProcessor;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.kafka.support.Acknowledgment;

import java.time.Duration;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RelationOutboxTest {
    private static final String FOLLOW =
            "{\"type\":\"FollowCreated\",\"fromUserId\":101,\"toUserId\":202,\"id\":7001}";
    private static final String CANCEL =
            "{\"type\":\"FollowCanceled\",\"fromUserId\":101,\"toUserId\":202,\"id\":null}";
    private final ObjectMapper json = new ObjectMapper();
    private final RelationMapper mapper = mock(RelationMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
    private final UserCounterService counters = mock(UserCounterService.class);
    private final Acknowledgment ack = mock(Acknowledgment.class);
    private final CanalOutboxConsumer consumer = new CanalOutboxConsumer(json,
            new RelationEventProcessor(mapper, redis, counters, new RelationPageCache(redis)));

    private String message(ObjectNode... rows) {
        ObjectNode envelope = json.createObjectNode().put("table", "outbox").put("type", "INSERT");
        envelope.putArray("data").addAll(java.util.List.of(rows));
        return envelope.toString();
    }

    private ObjectNode canalRow(String eventId, String payload) {
        CanalEntry.RowData row = CanalEntry.RowData.newBuilder()
                .addAfterColumns(CanalEntry.Column.newBuilder().setName("id").setValue(eventId))
                .addAfterColumns(CanalEntry.Column.newBuilder().setName("payload").setValue(payload))
                .build();
        return CanalKafkaBridge.outboxRow(json, row);
    }

    @Test
    void distinctActionsSurviveAndReplaysAcrossRelaysAreIgnored() throws Exception {
        Set<String> keys = new HashSet<>();
        when(redis.opsForValue().setIfAbsent(anyString(), eq("1"), eq(Duration.ofMinutes(10))))
                .thenAnswer(call -> keys.add(call.getArgument(0, String.class)));

        consumer.onMessage(message(canalRow("9001", FOLLOW), canalRow("9002", CANCEL),
                canalRow("9003", FOLLOW), canalRow("9004", CANCEL)), ack);
        // 本地转发使用数字 ID，重放同一批事件时应命中 Canal 写过的键。
        consumer.onMessage(message(json.createObjectNode().put("id", 9003L).put("payload", FOLLOW),
                json.createObjectNode().put("id", 9004L).put("payload", CANCEL)), ack);

        assertEquals(Set.of("dedup:rel:9001", "dedup:rel:9002", "dedup:rel:9003", "dedup:rel:9004"), keys);
        verify(mapper, times(2)).insertFollower(7001L, 202L, 101L, 1);
        verify(mapper, times(2)).cancelFollower(202L, 101L);
        verify(counters, times(2)).incrementFollowers(202L, 1);
        verify(counters, times(2)).incrementFollowers(202L, -1);
        verify(counters, times(2)).incrementFollowings(101L, 1);
        verify(counters, times(2)).incrementFollowings(101L, -1);
        verify(redis, times(4)).delete("uf:page:flws:101");
        verify(redis, times(4)).delete("uf:page:fans:202");
        verify(ack, times(2)).acknowledge();
    }

    @Test
    void legacyCanalMessagesUseOriginalKeys() throws Exception {
        ValueOperations<String, String> values = redis.opsForValue();
        consumer.onMessage(message(json.createObjectNode().put("payload", FOLLOW),
                json.createObjectNode().put("payload", CANCEL)), ack);

        verify(values).setIfAbsent("dedup:rel:FollowCreated:101:202:7001", "1", Duration.ofMinutes(10));
        verify(values).setIfAbsent("dedup:rel:FollowCanceled:101:202:0", "1", Duration.ofMinutes(10));
        verify(ack).acknowledge();
    }

    @Test
    void unrelatedEventsDoNotReserveRelationKeys() throws Exception {
        consumer.onMessage(message(canalRow("9005", "{\"entity\":\"knowpost\",\"op\":\"upsert\"}")), ack);
        verifyNoInteractions(redis, mapper, counters);
        verify(ack).acknowledge();
    }

    @Test
    void redisFailureIsNotAcknowledgedAsDuplicate() {
        when(redis.opsForValue().setIfAbsent("dedup:rel:9001", "1", Duration.ofMinutes(10)))
                .thenThrow(new IllegalStateException("Redis unavailable"));
        assertThrows(IllegalStateException.class, () -> consumer.onMessage(message(canalRow("9001", FOLLOW)), ack));
        verifyNoInteractions(ack, mapper, counters);
    }
}
