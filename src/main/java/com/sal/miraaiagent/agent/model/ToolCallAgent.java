package com.sal.miraaiagent.agent.model;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONUtil;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatOptions;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.tool.ToolCallback;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.springdoc.core.utils.Constants.NULL;

@EqualsAndHashCode(callSuper = true)
@Data
@Slf4j
public class ToolCallAgent extends ReActAgent{
    private static final String TERMINATE_TOOL = "doTerminate";
    private static final String PLAN_REPAIR = """
            上一轮未提交完整的行程 JSON，任务还不能结束。请根据已取得的工具结果补全行程。
            使用包含 title、city、days、planDays、budgetEstimate、assumptions、sources 的 JSON 对象。
            每天用 day 和 items，每个停留项写明 name 和 startTime；完整覆盖用户请求。无法核实的信息标为待确认。
            先提交完整 JSON 再结束。本轮也可以直接输出 JSON，不调用工具。
            """;

    private final boolean requireTripPlan;
    private ObjectNode validatedPlan;
    private String validatedPlanText;
    private boolean repairPlan;

    //可用的工具
    private final ToolCallback[] availableTools;

    //保存工作调用信息的相应结果（要调用哪些工具）
    private ChatResponse toolCallChatResponse;

    //工具调用管理者
    private final ToolCallingManager toolCallingManager;

    //禁用 Spring AI 内置的工具调用机制，自己维护选项和消息上下文
    private ChatOptions chatOptions;

    public ToolCallAgent(ToolCallback[] availableTools){
        this(availableTools, false);
    }

    protected ToolCallAgent(ToolCallback[] availableTools, boolean requireTripPlan) {
        super();
        this.availableTools = availableTools;
        this.requireTripPlan = requireTripPlan;
        this.toolCallingManager = ToolCallingManager.builder().build();
        this.chatOptions = DashScopeChatOptions.builder()
                .withInternalToolExecutionEnabled(false)
                .build();
    }

    /**
     * 处理当前状态并决定下一步行动
     *
     * @return 是否需要执行行动
     */
    @Override
    public boolean think() {
        //1.校验提示词，拼接用户提示词
        String nextPrompt = repairPlan ? PLAN_REPAIR : getNextStepPrompt();
        if(nextPrompt != NULL && !nextPrompt.isEmpty()){
            UserMessage userMessage = new UserMessage(nextPrompt);
            getMessageList().add(userMessage);
        }
        //2.调用AI大模型，获取工具调用结果
        List<Message> messageList = getMessageList();
        Prompt prompt = new Prompt(messageList, chatOptions);
        try {
            ChatResponse chatResponse = getChatClient().prompt(prompt)
                    .system(getSystemPrompt())
                    .toolCallbacks(availableTools)
                    .call()
                    .chatResponse();
            //记录响应，用于等下 Act
            this.toolCallChatResponse = chatResponse;
            //3.解析调用工具的结果，获取要调用的工具
            //助手消息
            AssistantMessage assistantMessage = chatResponse.getResult().getOutput();

            //获取要调用的工具列表
            List<AssistantMessage.ToolCall> toolCallList = assistantMessage.getToolCalls();

            //输出提示信息
            String results = assistantMessage.getText();
            if (requireTripPlan) {
                ObjectNode plan = TripPlanValidator.findCompletePlan(results);
                if (plan != null) {
                    validatedPlan = plan;
                    validatedPlanText = results;
                    repairPlan = false;
                }
                boolean requestsTermination = toolCallList.stream().anyMatch(call -> TERMINATE_TOOL.equals(call.name()));
                if (validatedPlan == null && (requestsTermination || toolCallList.isEmpty())) {
                    rejectIncompletePlan(assistantMessage, requestsTermination);
                    return false;
                }
                if (toolCallList.isEmpty()) {
                    getMessageList().add(assistantMessage);
                    finishWithValidatedPlan();
                    return false;
                }
            }
            log.info(getName() + "的思考：" + results);
            log.info(getName() + "选择调用了" + toolCallList.size() +"个工具");
            String toolCallInfo = toolCallList.stream()
                    .map(toolCall -> String.format("工具名称：%s, 参数：%s", toolCall.name(), toolCall.arguments()))
                    .collect(Collectors.joining("\n"));
            log.info(toolCallInfo);
            //如果不需要调用工具，返回false
            if(toolCallList.isEmpty()){
                //只有不需要调用工具时，才需要手动记录助手消息
                getMessageList().add(assistantMessage);
                emitEvent(new AgentEvent("final", getCurrentStep(), results, null, structuredData(results)));
                setState(AgentState.FINISHED);
                return false;
            }else{
                //需要调用工具时无需手动记录助手消息，因为调用工具时会自动记录
                if (results != null && !results.isBlank()) {
                    emitEvent(new AgentEvent("thought", getCurrentStep(), results, null, null));
                }
                toolCallList.forEach(toolCall -> emitEvent(new AgentEvent("tool_call", getCurrentStep(),
                        "正在调用工具", toolCall.name(), null)));
                return true;
            }
        } catch (Exception e) {
            log.error(getName() + "的思考过程遇到了问题：" + e.getMessage());
            emitEvent(new AgentEvent("error", getCurrentStep(), "模型思考失败：" + e.getMessage(), null, null));
            setState(AgentState.ERROR);
            return false;
        }

    }

    private void rejectIncompletePlan(AssistantMessage message, boolean requestsTermination) {
        List<Message> history = new ArrayList<>(getMessageList());
        history.add(message);
        if (requestsTermination) {
            // Match each tool id so the provider accepts the next model turn.
            var responses = message.getToolCalls().stream().map(call -> {
                String reason = TERMINATE_TOOL.equals(call.name())
                        ? "终止被拒绝：先在助手正文中提交完整行程 JSON。"
                        : "本批次未执行；如仍需要此工具，请单独调用。";
                emitEvent(new AgentEvent("tool_result", getCurrentStep(), reason, call.name(), null));
                return new ToolResponseMessage.ToolResponse(call.id(), call.name(),
                        JSONUtil.createObj().set("error", reason).toString());
            }).toList();
            history.add(ToolResponseMessage.builder().responses(responses).build());
        } else {
            emitEvent(new AgentEvent("thought", getCurrentStep(), "正在补全行程。", null, null));
        }
        setMessageList(history);
        repairPlan = true;
        log.info("Trip plan completion blocked at step {}, termination requested: {}", getCurrentStep(), requestsTermination);
    }

    private void finishWithValidatedPlan() {
        emitEvent(new AgentEvent("final", getCurrentStep(), validatedPlanText, null, validatedPlan));
        setState(AgentState.FINISHED);
    }

    /**
     * 执行工具调用并处理结果
     *
     * @return 执行结果
     */
    @Override
    public String act() {
        if(!toolCallChatResponse.hasToolCalls()){
            return "没有工具需要调用";
        }
        if (requireTripPlan && validatedPlan == null && toolCallChatResponse.getResult().getOutput()
                .getToolCalls().stream().anyMatch(call -> TERMINATE_TOOL.equals(call.name()))) {
            throw new IllegalStateException("TripManus termination requires a validated itinerary");
        }
        //调用工具
        Prompt prompt = new Prompt(getMessageList(), chatOptions);
        ToolExecutionResult toolExecutionResult = toolCallingManager.executeToolCalls(prompt, toolCallChatResponse);
        //记录消息上下文，conversationHistory 已经包含了助手消息和工具调用结果
        setMessageList(toolExecutionResult.conversationHistory());
        ToolResponseMessage toolResponseMessage = (ToolResponseMessage) CollUtil.getLast(toolExecutionResult.conversationHistory());
        //先将工具结果发送给客户端，再处理终止事件，避免最终事件之后的结果被前端丢弃。
        String results = toolResponseMessage.getResponses().stream()
                .map(response -> "工具" + response.name() + "的调用结果：" + response.responseData())
                .collect(Collectors.joining("\n"));
        toolResponseMessage.getResponses().forEach(response -> emitEvent(new AgentEvent(
                "tool_result", getCurrentStep(), summarizeToolResult(response.responseData()), response.name(), null)));
        log.info(results);

        boolean terminateToolCalled = toolResponseMessage.getResponses().stream()
                .anyMatch(response -> TERMINATE_TOOL.equals(response.name()));
        if (terminateToolCalled) {
            if (requireTripPlan) {
                finishWithValidatedPlan();
                return results;
            }
            AssistantMessage assistantMessage = toolCallChatResponse.getResult().getOutput();
            String finalText = assistantMessage.getText();
            if (finalText == null || finalText.isBlank()) {
                finalText = "Agent 已结束，但没有生成最终行程内容。请调整需求后重试。";
            }
            emitEvent(new AgentEvent("final", getCurrentStep(), finalText, null, structuredData(finalText)));
            setState(AgentState.FINISHED);
        }
        return results;
    }

    private Object structuredData(String text) {
        if (text == null || text.isBlank()) return null;
        String candidate = text.trim().replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "");
        try {
            if (candidate.startsWith("{")) return JSONUtil.parseObj(candidate);
            if (candidate.startsWith("[")) return JSONUtil.parseArray(candidate);
        } catch (Exception ignored) {
            // Keep the final response available when the model returns Markdown instead of JSON.
        }
        return text;
    }

    private String summarizeToolResult(String responseData) {
        if (responseData == null || responseData.isBlank()) return "工具已返回空结果。";
        try {
            var json = JSONUtil.parseObj(responseData);
            String error = json.getStr("error");
            if (error != null && !error.isBlank()) return "工具调用失败：" + error;
            return "工具已成功返回结果。";
        } catch (Exception ignored) {
            return "工具已返回结果。";
        }
    }
}
