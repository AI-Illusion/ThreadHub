package com.threadhub.relation.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.threadhub.common.exception.BusinessException;
import com.threadhub.relation.api.RelationPage;
import com.threadhub.relation.mapper.RelationMapper;
import com.threadhub.relation.model.RelationCursor;
import com.threadhub.relation.outbox.OutboxMapper;
import com.threadhub.relation.service.RelationPageCache;
import com.threadhub.user.domain.User;
import com.threadhub.user.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.Limit;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RelationCursorTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
    private final RelationMapper mapper = mock(RelationMapper.class);
    private final UserMapper users = mock(UserMapper.class);
    private final RelationPageCache cache = new RelationPageCache(redis);
    private final RelationServiceImpl service = new RelationServiceImpl(mapper, mock(OutboxMapper.class),
            redis, new ObjectMapper(), users, cache);
    private static final LocalDateTime TIME = LocalDateTime.parse("2026-01-02T03:04:05.007");

    @BeforeEach
    void defaultToColdRedis() {
        when(redis.opsForZSet().reverseRangeByLex(anyString(),
                org.mockito.ArgumentMatchers.<Range<String>>any(), any(Limit.class))).thenReturn(Set.of());
        clearInvocations(redis);
    }

    private static RelationCursor row(long id) {
        return new RelationCursor(TIME, id);
    }

    private static User user(long id) {
        return User.builder().id(id).nickname("u" + id).build();
    }

    @Test
    void lexicalOrderMatchesTimeThenNumericIdAndKeepsLongPrecision() {
        RelationCursor large = row(Long.MAX_VALUE);
        assertEquals(large, RelationCursor.parse(large.encode()));
        assertTrue(row(100).encode().compareTo(row(99).encode()) > 0);
        assertTrue(new RelationCursor(TIME.plusNanos(1_000_000), 1).encode().compareTo(large.encode()) > 0);
    }

    @Test
    void rejectsInvalidTokensBeforeLoading() {
        for (String bad : List.of("", "123", "20261302030405007:0000000000000000001",
                "20260102030405007:9999999999999999999")) {
            assertThrows(BusinessException.class, () -> service.followersPage(202, 20, bad));
        }
        verifyNoInteractions(mapper, users);
    }

    @Test
    void coldPagesUseLastReturnedRowAndContinueAfterAnchorIsRemoved() {
        when(mapper.followersPage(202L, null, 101)).thenReturn(List.of(row(101), row(100), row(99)));
        when(users.listByIds(List.of(101L, 100L))).thenReturn(List.of(user(100), user(101)));
        RelationPage first = service.followersPage(202, 2, null);
        assertTrue(first.hasMore());
        assertEquals(row(100).encode(), first.nextCursor());
        assertEquals(List.of("101", "100"), first.list().stream().map(RelationPage.Item::id).toList());

        // 100 已取关，无须通过其当前排名定位，数据库直接按上一页的双字段边界查。
        when(mapper.followersPage(202L, row(100), 3)).thenReturn(List.of(row(99), row(9)));
        when(users.listByIds(List.of(99L, 9L))).thenReturn(List.of(user(99), user(9)));
        RelationPage last = service.followersPage(202, 2, first.nextCursor());
        assertFalse(last.hasMore());
        assertNull(last.nextCursor());
        assertEquals(List.of("99", "9"), last.list().stream().map(RelationPage.Item::id).toList());
    }

    @Test
    void cacheHitExcludesBoundAndHonorsEndOfList() {
        ZSetOperations<String, String> zset = redis.opsForZSet();
        Range<String> range = Range.leftUnbounded(Range.Bound.exclusive(row(100).encode()));
        when(zset.reverseRangeByLex(eq("uf:page:flws:202"), eq(range), any(Limit.class)))
                .thenReturn(new LinkedHashSet<>(List.of(row(99).encode(), row(9).encode(), "!")));
        when(users.listByIds(List.of(99L, 9L))).thenReturn(List.of(user(99), user(9)));
        RelationPage page = service.followingPage(202, 20, row(100).encode());
        assertEquals(2, page.list().size());
        assertFalse(page.hasMore());
        verifyNoInteractions(mapper);
    }

    @Test
    void truncatedWindowFallsBackToOriginalBoundary() {
        ZSetOperations<String, String> zset = redis.opsForZSet();
        when(zset.reverseRangeByLex(eq("uf:page:flws:202"), org.mockito.ArgumentMatchers.<Range<String>>any(), any(Limit.class)))
                .thenReturn(Set.of(row(99).encode()));
        when(mapper.followingPage(202L, row(100), 3)).thenReturn(List.of(row(99), row(98), row(97)));
        when(users.listByIds(List.of(99L, 98L))).thenReturn(List.of(user(99), user(98)));
        RelationPage page = service.followingPage(202, 2, row(100).encode());
        assertEquals(row(98).encode(), page.nextCursor());
        assertTrue(page.hasMore());
    }

    @Test
    void hotCacheSurvivesSeveralTiedPagesAndIsInvalidated() {
        String key = RelationPageCache.followers(202);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), eq(List.of(key)),
                any(Object[].class))).thenReturn(1L);
        List<RelationCursor> all = List.of(row(105), row(104), row(103), row(102), row(101));
        cache.fetch(key, null, 3, () -> true, n -> all);
        clearInvocations(redis);
        assertEquals(all.subList(2, 5), cache.fetch(key, row(104), 3, () -> true, n -> fail()));
        assertEquals(List.of(row(101)), cache.fetch(key, row(102), 3, () -> true, n -> fail()));
        verifyNoInteractions(redis);
        cache.invalidate(101, 202);
        assertTrue(cache.fetch(key, row(102), 3, () -> true, n -> List.of()).isEmpty());
    }
}
