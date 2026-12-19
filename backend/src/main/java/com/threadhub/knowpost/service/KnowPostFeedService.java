package com.threadhub.knowpost.service;

import com.threadhub.knowpost.api.dto.FeedPageResponse;

/**
 * 文章 Feed 业务接口。
 */
public interface KnowPostFeedService {
    FeedPageResponse getPublicFeed(int page, int size, Long currentUserIdNullable);

    FeedPageResponse getMyPublished(long userId, int page, int size);
}