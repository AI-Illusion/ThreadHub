package com.threadhub.relation.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.threadhub.relation.mapper.RelationMapper;
import com.threadhub.relation.service.RelationPageCache;
import com.threadhub.relation.outbox.OutboxMapper;
import com.threadhub.user.mapper.UserMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

import java.nio.ByteBuffer;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class RelationTopCacheTest {
    @ParameterizedTest
    @CsvSource({
            "499999, 500000, false",
            "500000,      0, true",
            "500001,      0, true"
    })
    void localCacheUsesFollowersNotPosts(int followers, int posts, boolean cacheExpected) {
        RelationMapper mapper = mock(RelationMapper.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
        RelationServiceImpl service = new RelationServiceImpl(mapper, mock(OutboxMapper.class),
                redis, new ObjectMapper(), mock(UserMapper.class), new RelationPageCache(redis));

        // ucnt 按关注数、粉丝数、发文数、获赞数、获收藏数的顺序存放大端整数。
        byte[] counts = ByteBuffer.allocate(20).putInt(0).putInt(followers).putInt(posts)
                .putInt(0).putInt(0).array();
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisCallback<byte[]>>any())).thenReturn(counts);
        when(mapper.listFollowerRows(202L, 20, 0)).thenReturn(Map.of(
                101L, Map.of("fromUserId", 101L, "createdAt", new Timestamp(1000L))));
        ZSetOperations<String, String> zset = redis.opsForZSet();
        String key = "uf:fans:202";
        when(zset.reverseRange(key, 0, 19)).thenReturn(Set.of()).thenReturn(Set.of("101"));
        when(zset.reverseRange(key, 0, 499)).thenReturn(Set.of("101"));

        // 第一次访问从数据库回填。第二次访问只有达到粉丝门槛时才应绕过 Redis。
        assertEquals(List.of(101L), service.followers(202L, 20, 0));
        clearInvocations(zset);
        assertEquals(List.of(101L), service.followers(202L, 20, 0));
        verify(zset, times(cacheExpected ? 0 : 1)).reverseRange(key, 0, 19);
    }
}
