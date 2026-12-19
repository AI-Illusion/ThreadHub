package com.threadhub.llm.service;

/**
 * 文章摘要生成接口。
 */
public interface KnowPostDescriptionService {

    String generateDescription(String content);
}