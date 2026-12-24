package com.threadhub.search.service.impl;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.query_dsl.FunctionBoostMode;
import co.elastic.clients.elasticsearch._types.query_dsl.FunctionScoreMode;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import com.threadhub.counter.service.CounterService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class SearchServiceImplTest {
    @Test
    void likesStillContributeToTextScoreWhenViewsAreZero() throws IOException {
        ElasticsearchClient es = mock(ElasticsearchClient.class, CALLS_REAL_METHODS);
        doReturn(mock(SearchResponse.class)).when(es).search(any(SearchRequest.class), eq(Map.class));
        SearchServiceImpl service = new SearchServiceImpl(es, mock(CounterService.class));
        ReflectionTestUtils.setField(service, "contentIndex", "test_posts");

        service.search("Redis", 20, null, null, null);

        var request = ArgumentCaptor.forClass(SearchRequest.class);
        verify(es).search(request.capture(), eq(Map.class));
        var scoring = request.getValue().query().functionScore();
        assertEquals(FunctionScoreMode.Sum, scoring.scoreMode());
        assertEquals(FunctionBoostMode.Sum, scoring.boostMode());
        assertEquals("like_count", scoring.functions().get(0).fieldValueFactor().field());
        assertEquals("view_count", scoring.functions().get(1).fieldValueFactor().field());
    }
}
