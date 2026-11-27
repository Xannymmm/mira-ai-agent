package com.sal.miraaiagent.controller;

import com.sal.miraaiagent.agent.model.TripManus;
import com.sal.miraaiagent.app.TripApp;
import jakarta.annotation.Resource;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;

import java.io.IOException;

@RestController
@RequestMapping("/ai")
public class AiController {

    @Resource
    private TripApp tripApp;

    @Resource
    @Qualifier("tripTools")
    private ToolCallback[] tripTools;

    @Resource
    private ChatModel dashscopeChatModel;
    /**
     * 行程顾问同步对话
     * @param message
     * @param chatId
     * @return
     */
    @GetMapping("/trip_app/chat/sync")
    public String doChatWithTripAppSync(String message, String chatId) {
        return tripApp.doChat(message, chatId);
    }

    /**
     * 行程顾问 SSE 流式对话
     */
    @GetMapping(value = "/trip_app/chat/sse", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> doChatWithTripAppSse(String message, String chatId){
        return tripApp.doChatWithRagByStream(message, chatId);
    }

    /**
     * 行程顾问 Server Sent Event
     */
    @GetMapping("/trip_app/chat/server_sent_event")
    public Flux<ServerSentEvent<String>> doChatWithTripAppServerSentEvent(String message, String chatId){
        return tripApp.doChatWithRagByStream(message, chatId)
                .map( chunk -> ServerSentEvent.<String>builder()
                        .data(chunk)
                        .build());
    }

    /**
     * 行程顾问 SseEmitter
     */
    @GetMapping("/trip_app/chat/SseEmitter")
    public SseEmitter doChatWithTripAppSseEmitter(String message, String chatId) {
        //创建一个超时时间较长的 SseEmitter
        SseEmitter sseEmitter = new SseEmitter(180000L);
        //获取Flux响应式数据流并直接通过订阅推送给 SseEmitter
        tripApp.doChatWithRagByStream(message, chatId)
                .subscribe(chunk -> {
                    try {
                        sseEmitter.send(chunk);
                    } catch (IOException e) {
                        sseEmitter.completeWithError(e);
                    }
                }, sseEmitter::completeWithError, sseEmitter::complete);
        return sseEmitter;
    }

    /**
     * SSE 流式调用 Manus 超级智能体
     */
    @GetMapping("/trip_manus/chat")
    public SseEmitter doChatWithTripManus(String message) {
        TripManus tripManus = new TripManus(tripTools, dashscopeChatModel);
        return tripManus.runStream(message);
    }
}
