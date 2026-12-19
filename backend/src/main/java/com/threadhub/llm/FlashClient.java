package com.threadhub.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.http.MediaType;
import reactor.core.publisher.Flux;
import java.time.Duration;
import java.util.List;
import java.util.Map;

// The bundled Spring AI connector predates the Flash thinking toggle.
@Profile("threadhub-docker")
@Component
public class FlashClient {
    private final WebClient client;
    private final String model;
    private final ObjectMapper json;

    public FlashClient(@Value("${spring.ai.deepseek.api-key}") String key,
                       @Value("${spring.ai.deepseek.chat.options.model}") String model, ObjectMapper json) {
        this.model = model;
        this.json = json;
        this.client = WebClient.builder().baseUrl("https://api.deepseek.com")
            .defaultHeaders(h -> h.setBearerAuth(key)).build();
    }
    public Flux<String> answer(String system, String user, int limit) {
        var params = Map.of("model",model, "max_tokens",Math.clamp(limit,64,2048),
                "stream",true, "thinking",Map.of("type","disabled"),
                "messages",List.of(Map.of("role","system","content",system),Map.of("role","user","content",user)));
        return client.post().uri("/chat/completions").contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM).bodyValue(params).retrieve().bodyToFlux(String.class)
                .takeUntil("[DONE]"::equals).filter(s -> !s.isBlank() && !s.equals("[DONE]"))
                .map(s -> {
                    try { return json.readTree(s).at("/choices/0/delta/content").asText(""); }
                    catch(Exception e) { throw new IllegalStateException("Invalid completion stream"); }
                }).filter(s -> !s.isEmpty()).timeout(Duration.ofSeconds(45))
                .switchIfEmpty(Flux.error(new IllegalStateException("Empty completion")));
    }
    public String summary(String system,String user) {
        return answer(system,user,180).collectList().map(parts -> String.join("",parts))
                .block(Duration.ofSeconds(60));
    }
}