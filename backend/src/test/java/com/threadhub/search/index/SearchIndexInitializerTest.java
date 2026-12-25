package com.threadhub.search.index;

import co.elastic.clients.elasticsearch._types.mapping.TypeMapping;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SearchIndexInitializerTest {
    @Test
    void createsIkTextFieldsAndPreservesCompletionAndExactTags() throws IOException {
        var request = SearchIndexInitializer.createRequest("posts");
        var mapping = request.mappings();
        SearchIndexInitializer.verifyAnalyzers("posts", mapping);
        assertTrue(mapping.properties().get("title_suggest").isCompletion());
        assertTrue(mapping.properties().get("tags").isKeyword());
    }

    @Test
    void rejectsLegacyOrPartiallyMigratedIndices() {
        for (String legacy : List.of("title", "body", "description")) {
            var mapping = new TypeMapping.Builder();
            for (String field : List.of("title", "body", "description")) {
                mapping.properties(field, p -> p.text(t -> field.equals(legacy)
                        ? t.analyzer("cjk") : t.analyzer("ik_max_word").searchAnalyzer("ik_smart")));
            }
            var error = assertThrows(IllegalStateException.class,
                    () -> SearchIndexInitializer.verifyAnalyzers("posts", mapping.build()));
            assertTrue(error.getMessage().contains("posts." + legacy));
        }
    }
}
