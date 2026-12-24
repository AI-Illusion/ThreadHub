package com.threadhub.relation.processor;

import com.threadhub.relation.event.RelationEvent;
import com.threadhub.relation.mapper.RelationMapper;
import com.threadhub.relation.service.RelationPageCache;
import org.springframework.data.redis.core.StringRedisTemplate;
import com.threadhub.counter.service.UserCounterService;
import org.springframework.stereotype.Service;
import java.time.Duration;

/**
 * 关系事件处理器。
 * 职责：对 FollowCreated/FollowCanceled 事件进行去重、防抖与幂等处理，落库更新粉丝表，维护关注/粉丝 ZSet 缓存与 TTL，并原子更新用户维度计数（SDS）。
 */
@Service
public class RelationEventProcessor {
    private final RelationMapper mapper;
    private final StringRedisTemplate redis;
    private final UserCounterService userCounterService;

    private final RelationPageCache pageCache;

    public RelationEventProcessor(RelationMapper mapper, StringRedisTemplate redis,
                                  UserCounterService userCounterService, RelationPageCache pageCache) {
        this.pageCache = pageCache;
        this.mapper = mapper;
        this.redis = redis;
        this.userCounterService = userCounterService;
    }

    /**
     * 处理关系事件：入库、更新缓存、刷新计数，并进行幂等去重。
     * @param outboxId Outbox 事件主键，旧版 Canal 消息可能缺失
     * @param evt 关系事件
     */
    public void process(String outboxId, RelationEvent evt) {
        String dedupKey = "dedup:rel:" + outboxId;
        if (outboxId == null || outboxId.isBlank()) {
            // 兼容升级前积压的消息，沿用原键，不能把所有旧消息都映射到同一个空 ID。
            dedupKey = "dedup:rel:" + evt.type() + ":" + evt.fromUserId() + ":" + evt.toUserId()
                    + ":" + (evt.id() == null ? "0" : evt.id());
        }
        Boolean first = redis.opsForValue().setIfAbsent(dedupKey, "1", Duration.ofMinutes(10));
        if (first == null) {
            throw new IllegalStateException("Redis did not return a deduplication result");
        }
        if (!first) {
            return;
        }
        if ("FollowCreated".equals(evt.type())) {
            // 异步插入粉丝表
            mapper.insertFollower(evt.id(), evt.toUserId(), evt.fromUserId(), 1);
            long now = System.currentTimeMillis();

            // 更新关注表与粉丝表缓存：ZSet 按时间分数维护最近项，设置短 TTL 减少陈旧数据
            redis.opsForZSet().add("uf:flws:" + evt.fromUserId(), String.valueOf(evt.toUserId()), now);
            redis.opsForZSet().add("uf:fans:" + evt.toUserId(), String.valueOf(evt.fromUserId()), now);
            redis.expire("uf:flws:" + evt.fromUserId(), Duration.ofHours(2));
            redis.expire("uf:fans:" + evt.toUserId(), Duration.ofHours(2));

            // 更新关注数与粉丝数
            userCounterService.incrementFollowings(evt.fromUserId(), 1);
            userCounterService.incrementFollowers(evt.toUserId(), 1);
        } else if ("FollowCanceled".equals(evt.type())) {
            mapper.cancelFollower(evt.toUserId(), evt.fromUserId());

            // 更新关注表与粉丝表缓存：移除 ZSet 项并刷新 TTL
            redis.opsForZSet().remove("uf:flws:" + evt.fromUserId(), String.valueOf(evt.toUserId()));
            redis.opsForZSet().remove("uf:fans:" + evt.toUserId(), String.valueOf(evt.fromUserId()));
            redis.expire("uf:flws:" + evt.fromUserId(), Duration.ofHours(2));
            redis.expire("uf:fans:" + evt.toUserId(), Duration.ofHours(2));

            // 更新关注数与粉丝数
            userCounterService.incrementFollowings(evt.fromUserId(), -1);
            userCounterService.incrementFollowers(evt.toUserId(), -1);
        }
        pageCache.invalidate(evt.fromUserId(), evt.toUserId());
    }
}
