package com.threadhub.local;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.threadhub.relation.outbox.OutboxTopics;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

// Single local instance only. Record deliveries separately and keep original outbox rows intact.
@Profile("threadhub-local")
@Component
@RequiredArgsConstructor
public class LocalOutboxRelay {
    private final JdbcTemplate db;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper;

    @PostConstruct
    void prepare() {
        db.execute("CREATE TABLE IF NOT EXISTS zg_local_delivered (id BIGINT UNSIGNED PRIMARY KEY)");
    }

    @Scheduled(initialDelay=4000, fixedDelay=1500)
    public void forward() throws Exception {
        var rows = db.queryForList("""
            SELECT o.id, CAST(o.payload AS CHAR CHARACTER SET utf8mb4) AS payload
            FROM outbox o LEFT JOIN zg_local_delivered d ON d.id=o.id
            WHERE d.id IS NULL ORDER BY o.created_at, o.id LIMIT 50
            """);
        for (var row : rows) {
            var message = Map.of("table","outbox","type","INSERT","data",List.of(row));
            kafka.send(OutboxTopics.CANAL_OUTBOX, mapper.writeValueAsString(message)).get(8, TimeUnit.SECONDS);
            db.update("INSERT INTO zg_local_delivered (id) VALUES (?)",row.get("id"));
        }
    }
}
