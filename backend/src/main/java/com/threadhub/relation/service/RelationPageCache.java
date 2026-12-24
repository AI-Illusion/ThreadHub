package com.threadhub.relation.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.threadhub.relation.model.RelationCursor;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.Limit;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;

/**
 * 只缓存从首条开始的连续区间。旧 ZSet 可由单条事件任意填充，无法判定中间是否缺行。
 * 新 ZSet 的分数统一为 0，以定长时间和 ID 的组合做字典序范围查询。
 */
@Component
public class RelationPageCache {
    private static final int NORMAL_SIZE = 100;
    private static final int HOT_SIZE = 500;
    // 排在所有数字之前，区分列表已结束与缓存覆盖范围不足。
    private static final String END = "!";
    private static final DefaultRedisScript<Long> FILL = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[1]) == 1 then return 0 end
            for i = 1, #ARGV do
                redis.call('ZADD', KEYS[1], 0, ARGV[i])
            end
            return redis.call('EXPIRE', KEYS[1], 60)
            """, Long.class);

    private final StringRedisTemplate redis;
    // 其他实例消费取关事件时，本机也只短暂保留旧数据。
    private final Cache<String, List<String>> hot = Caffeine.newBuilder()
            .maximumSize(1000).expireAfterWrite(Duration.ofSeconds(15)).build();

    public RelationPageCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public static String following(long userId) {
        return "uf:page:flws:" + userId;
    }

    public static String followers(long userId) {
        return "uf:page:fans:" + userId;
    }

    public void invalidate(long from, long to) {
        for (String key : List.of(following(from), followers(to))) {
            hot.invalidate(key);
            redis.delete(key);
        }
    }

    /** need 包含判断 hasMore 的额外一条。未命中时按原始边界查库，不拼接不连续的结果。 */
    public List<RelationCursor> fetch(String key, RelationCursor before, int need,
                                      BooleanSupplier isHot, IntFunction<List<RelationCursor>> load) {
        String bound = before == null ? null : before.encode();
        List<String> snapshot = hot.getIfPresent(key);
        if (snapshot != null) {
            List<String> page = snapshot.stream().filter(s -> bound == null || s.compareTo(bound) < 0)
                    .limit(need).toList();
            if (covers(page, need)) {
                return decode(page, need);
            }
            return load.apply(need);
        }

        Range<String> range = bound == null ? Range.unbounded() : Range.leftUnbounded(Range.Bound.exclusive(bound));
        Set<String> cached = redis.opsForZSet().reverseRangeByLex(key, range,
                Limit.limit().count(before == null ? HOT_SIZE + 1 : need));
        if (cached != null && !cached.isEmpty()) {
            List<String> page = List.copyOf(cached);
            if (before == null && page.size() > NORMAL_SIZE + 1) {
                hot.put(key, page);
            }
            if (covers(page, need)) {
                return decode(page, need);
            }
        }
        if (before != null) {
            return load.apply(need);
        }

        boolean big = isHot.getAsBoolean();
        int window = big ? HOT_SIZE : NORMAL_SIZE;
        List<RelationCursor> rows = load.apply(window + 1);
        List<String> members = new ArrayList<>(rows.size() + 1);
        rows.forEach(row -> members.add(row.encode()));
        if (rows.size() <= window) {
            members.add(END);
        }
        Long filled = redis.execute(FILL, List.of(key), members.toArray());
        if (big && Long.valueOf(1).equals(filled)) {
            hot.put(key, List.copyOf(members));
        }
        return rows.subList(0, Math.min(need, rows.size()));
    }

    private static boolean covers(List<String> page, int need) {
        return page.size() >= need || (!page.isEmpty() && END.equals(page.getLast()));
    }

    private static List<RelationCursor> decode(List<String> page, int need) {
        return page.stream().limit(need).filter(s -> !END.equals(s)).map(RelationCursor::parse).toList();
    }
}
