package com.threadhub.search.index;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.mapping.TypeMapping;
import co.elastic.clients.elasticsearch.indices.CreateIndexRequest;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;

/** 建索引与旧索引迁移共用同一份映射，避免自动建索引时丢失 IK 配置。 */
@Service
@RequiredArgsConstructor
public class SearchIndexInitializer {
    private final ElasticsearchClient es;

    @Value("${threadhub.content-index:threadhub_content_index}")
    private String contentIndex;

    @PostConstruct
    public void ensureIndex() throws IOException {
        var indices = es.indices();
        if (!indices.exists(e -> e.index(contentIndex)).value()) {
            indices.create(createRequest(contentIndex));
        }

        // 仅更新配置不会改变已有倒排索引，旧索引必须重建。
        var mappings = indices.getMapping(m -> m.index(contentIndex)).mappings();
        if (mappings.isEmpty()) {
            throw new IllegalStateException("Missing search mapping for " + contentIndex);
        }
        mappings.forEach((name, record) -> verifyAnalyzers(name, record.mappings()));
    }

    static CreateIndexRequest createRequest(String name) throws IOException {
        try (var json = new ClassPathResource("search/content-index.json").getInputStream()) {
            return new CreateIndexRequest.Builder().index(name).withJson(json).build();
        }
    }

    static void verifyAnalyzers(String name, TypeMapping mapping) {
        for (String field : List.of("title", "body", "description")) {
            var property = mapping.properties().get(field);
            if (property == null || !property.isText()
                    || !"ik_max_word".equals(property.text().analyzer())
                    || !"ik_smart".equals(property.text().searchAnalyzer())) {
                throw new IllegalStateException("Incompatible search mapping for " + name + "." + field
                        + ". Reindex with IK before starting ThreadHub (see README.md).");
            }
        }
    }
}
