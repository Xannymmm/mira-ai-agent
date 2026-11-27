package com.sal.miraaiagent.agent.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.tool.ToolCallbacks;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class TripManusTerminationOfflineTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String REJECTED = "终止被拒绝：先在助手正文中提交完整行程 JSON。";
    private static final String PLAN = """
            {"title":"一日游","city":"测试城市","days":1,"planDays":[{"day":1,"planItems":[
              {"type":"attraction","activity":"游览园林","time":"23:59","location":"园林","details":"说明含有右括号 }"},
              {"type":"transport","name":"地铁","notes":"无固定出发时间"}
            ]}],"budgetEstimate":{"total":80},"assumptions":[],"sources":["离线测试"]}
            """;

    @Test
    void validPlanAtLatestClockTimeAllowsTerminationAndSerializesSse() throws Exception {
        var fixture = new Fixture(step -> termination("计划如下：\n```json\n" + PLAN + "```\n摘要", step));
        var events = readSse(fixture.agent);

        JsonNode finalEvent = finalEvent(events);
        assertEquals(1, fixture.terminator.calls);
        assertEquals(1, finalEvent.path("step").intValue());
        assertTrue(finalEvent.path("data").isObject());
        assertEquals(2, finalEvent.at("/data/planDays/0/items").size());
        assertEquals("游览园林", finalEvent.at("/data/planDays/0/items/0/name").asText());
        assertEquals("23:59", finalEvent.at("/data/planDays/0/items/0/startTime").asText());
        assertEquals(80, finalEvent.at("/data/budgetEstimate").intValue());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidPlans")
    void invalidPlanBlocksTerminationAndKeepsAgentRunning(String scenario, String invalid) {
        var fixture = new Fixture(step -> termination(invalid, step));
        List<AgentEvent> events = new ArrayList<>();
        fixture.agent.setEventSink(events::add);
        fixture.agent.setState(AgentState.RUNNING);
        fixture.agent.setCurrentStep(1);
        fixture.agent.step();

        assertEquals(0, fixture.terminator.calls);
        assertEquals(AgentState.RUNNING, fixture.agent.getState());
        assertTrue(events.stream().noneMatch(event -> "final".equals(event.type())));
        assertTrue(events.stream().anyMatch(event -> REJECTED.equals(event.content())));
    }

    static Stream<Arguments> invalidPlans() {
        return Stream.of(
                Arguments.of("缺少必填来源字段", PLAN.replace(",\"sources\":[\"离线测试\"]", "")),
                Arguments.of("无法解析的 JSON", "{\"title\":"),
                Arguments.of("申报天数超过实际天数", PLAN.replace("\"days\":1", "\"days\":2")),
                Arguments.of("时间超过 23:59", PLAN.replace("23:59", "24:00"))
        );
    }

    @Test
    void prematureTerminationOnlySucceedsAfterRepairAndPreservesToolId() throws Exception {
        var fixture = new Fixture(step -> termination(step == 1 ? "我将创建行程。" : PLAN, step));
        var events = readSse(fixture.agent);

        assertEquals(1, fixture.terminator.calls);
        assertEquals(2, fixture.prompts.size());
        assertEquals(1, events.stream().filter(event -> REJECTED.equals(event.path("content").asText())).count());
        assertEquals(2, finalEvent(events).path("step").intValue());
        var nextMessages = fixture.prompts.get(1).getInstructions();
        var toolResponse = nextMessages.stream()
                .filter(ToolResponseMessage.class::isInstance).map(ToolResponseMessage.class::cast)
                .findFirst().orElseThrow().getResponses().getFirst();
        assertEquals("id-1", toolResponse.id());
        assertTrue(toolResponse.responseData().contains(REJECTED));
        assertTrue(nextMessages.stream().filter(UserMessage.class::isInstance)
                .anyMatch(message -> message.getText().contains("上一轮未提交完整的行程 JSON")));
    }

    @Test
    void incompletePlainTextDoesNotBypassTheGate() throws Exception {
        var fixture = new Fixture(step -> AssistantMessage.builder()
                .content(step == 1 ? "稍后给你行程。" : PLAN).build());
        var events = readSse(fixture.agent);

        assertEquals(0, fixture.terminator.calls);
        assertEquals(2, finalEvent(events).path("step").intValue());
        assertTrue(finalEvent(events).path("data").isObject());
    }

    @Test
    void validPlanAtStepLimitCanStillTerminate() throws Exception {
        var fixture = new Fixture(step -> termination(step == 15 ? PLAN : "仍未完成", step));
        var events = readSse(fixture.agent);

        assertEquals(15, fixture.prompts.size());
        assertEquals(1, fixture.terminator.calls);
        assertEquals(15, finalEvent(events).path("step").intValue());
        assertTrue(finalEvent(events).path("data").isObject());
    }

    @Test
    void failedRepairAtStepLimitReturnsPartialFinalWithoutAnotherAttempt() throws Exception {
        var fixture = new Fixture(step -> termination("仍未完成", step));
        var events = readSse(fixture.agent);

        assertEquals(15, fixture.prompts.size());
        assertEquals(0, fixture.terminator.calls);
        assertEquals(15, events.stream().filter(event -> REJECTED.equals(event.path("content").asText())).count());
        JsonNode finalEvent = finalEvent(events);
        assertEquals(15, finalEvent.path("step").intValue());
        assertTrue(finalEvent.path("data").isNull());
        assertTrue(finalEvent.path("content").asText().contains("达到最大规划步数"));
    }

    private static AssistantMessage termination(String text, int step) {
        return AssistantMessage.builder().content(text)
                .toolCalls(List.of(new AssistantMessage.ToolCall("id-" + step, "function", "doTerminate", "{}")))
                .build();
    }

    private static List<JsonNode> readSse(TripManus agent) throws Exception {
        var mvc = standaloneSetup(new StubEndpoint(agent)).build();
        var requestResult = mvc.perform(get("/offline-trip").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted()).andReturn();
        requestResult.getAsyncResult(10_000);
        String body = mvc.perform(asyncDispatch(requestResult)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);

        List<JsonNode> events = new ArrayList<>();
        for (String line : body.lines().toList()) {
            if (line.startsWith("data:")) events.add(JSON.readTree(line.substring(5)));
        }
        assertFalse(events.isEmpty(), "Expected serialized SSE events");
        return events;
    }

    private static JsonNode finalEvent(List<JsonNode> events) {
        var finals = events.stream().filter(event -> "final".equals(event.path("type").asText())).toList();
        assertEquals(1, finals.size());
        return finals.getFirst();
    }

    @RestController
    static class StubEndpoint {
        private final TripManus agent;

        StubEndpoint(TripManus agent) {
            this.agent = agent;
        }

        @GetMapping(path = "/offline-trip", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
        SseEmitter trip() {
            return agent.runStream("规划一个一日游");
        }
    }

    private static final class Fixture {
        private final AtomicInteger modelCalls = new AtomicInteger();
        private final List<Prompt> prompts = new ArrayList<>();
        private final CountedTermination terminator = new CountedTermination();
        private final TripManus agent;

        Fixture(IntFunction<AssistantMessage> answer) {
            ChatModel stub = prompt -> {
                prompts.add(new Prompt(List.copyOf(prompt.getInstructions()), prompt.getOptions()));
                return new ChatResponse(List.of(new Generation(answer.apply(modelCalls.incrementAndGet()))));
            };
            agent = new TripManus(ToolCallbacks.from(terminator), stub);
        }
    }

    public static class CountedTermination {
        private int calls;

        @Tool(description = "Offline replacement for the termination tool")
        public String doTerminate() {
            calls++;
            return "done";
        }
    }
}
