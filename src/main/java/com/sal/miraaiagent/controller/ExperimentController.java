package com.sal.miraaiagent.controller;

import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.time.Duration;

/**
 * Deterministic SSE endpoint for HTTP/2 and HTTP/3 transport experiments.
 */
@RestController
@RequestMapping("/experiment")
public class ExperimentController {

    private static final long EVENT_INTERVAL_MILLIS = 100;
    private static final long TOKEN_COUNT = 50;

    @GetMapping(value = "/sse", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> streamFixedSse() {
        return Flux.interval(Duration.ofMillis(EVENT_INTERVAL_MILLIS))
                .take(TOKEN_COUNT + 1)
                .map(index -> ServerSentEvent.<String>builder()
                        .id(Long.toString(index))
                        .data(index == TOKEN_COUNT ? "[DONE]" : "token-000")
                        .build());
    }
}
