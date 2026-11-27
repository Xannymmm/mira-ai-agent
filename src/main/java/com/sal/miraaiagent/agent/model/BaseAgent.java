package com.sal.miraaiagent.agent.model;

import cn.hutool.core.util.StrUtil;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;


/**
 *
 */
@Data
@Slf4j
public abstract class BaseAgent {
    //核心属性
    private String name;

    //提示词
    private String systemPrompt;
    private String nextStepPrompt;

    //代理状态
    private AgentState state = AgentState.IDLE;

    //执行步骤控制
    private int currentStep = 0;
    private int maxSteps = 10;

    //LLM大模型
    private ChatClient chatClient;

    //Memory 记忆 （需要自主维护会话上下文）
    private List<Message> messageList = new ArrayList<>();
    private transient Consumer<AgentEvent> eventSink;

    protected void emitEvent(AgentEvent event) {
        Consumer<AgentEvent> sink = eventSink;
        if (sink != null) sink.accept(event);
    }

    /**
     * 运行代理
     */
    public String run(String userPrompt){
        //1.基础校验
        if(this.state != AgentState.IDLE){
            throw new RuntimeException("Cannot run agent from state:" + this.state);
        }
        if(StrUtil.isBlank(userPrompt)){
            throw new RuntimeException("Cannot run agent with empty user prompt");
        }

        //2.执行，更改状态
        this.state = AgentState.RUNNING;

        //记录消息上下文
        messageList.add(new UserMessage(userPrompt));

        //保存结果列表
        List<String> results = new ArrayList<>();

        try{
            //执行循环
            for(int i=0; i<maxSteps && this.state!=AgentState.FINISHED; i++){
                int stepNumber = i+1;
                currentStep = stepNumber;
                log.info("Executing step {}/{}", stepNumber, maxSteps);
                //单步执行
                String stepResult = step();
                String result = "Step" + stepNumber + ":"+ stepResult;
                results.add(result);
            }
            //检查是否超出步骤限制
            if(currentStep >= maxSteps){
                this.state = AgentState.FINISHED;
                results.add("Terminated: Reached max steps (" + maxSteps + ")");
            }
            return String.join("\n", results);
        }catch (Exception e){
            this.state = AgentState.ERROR;
            log.error("error executing agent", e);
            return "执行错误" + e.getMessage();
        }finally {
            //3.清理资源
            this.cleanUp();
        }
    }

    /**
     * 运行代理（SSE 流式输出）
     */
    public SseEmitter runStream(String userPrompt) {
        //创建一个超时时间较长的 SseEmitter
        SseEmitter sseEmitter = new SseEmitter(300000L);//5分钟超时

        //使用线程异步处理，避免阻塞主线程
        CompletableFuture.runAsync(() -> {
            try {
                //1.基础校验
                if (this.state != AgentState.IDLE) {
                    sseEmitter.send(new AgentEvent("error", currentStep,
                            "无法从当前状态启动 Agent: " + this.state, null, null), MediaType.APPLICATION_JSON);
                    sseEmitter.complete();
                    return;
                }
                if (StrUtil.isBlank(userPrompt)) {
                    sseEmitter.send(new AgentEvent("error", currentStep,
                            "行程需求不能为空。", null, null), MediaType.APPLICATION_JSON);
                    sseEmitter.complete();
                    return;
                }
            } catch (IOException e) {
                sseEmitter.completeWithError(e);
                return;
            }

            //2.执行，更改状态
            this.state = AgentState.RUNNING;
            this.eventSink = event -> {
                try {
                    sseEmitter.send(event, MediaType.APPLICATION_JSON);
                } catch (IOException e) {
                    this.state = AgentState.ERROR;
                    log.warn("Unable to send agent event", e);
                }
            };

            //记录消息上下文
            messageList.add(new UserMessage(userPrompt));

            try {
                //执行循环
                for (int i = 0; i < maxSteps && this.state == AgentState.RUNNING; i++) {
                    int stepNumber = i + 1;
                    currentStep = stepNumber;
                    log.info("Executing step {}/{}", stepNumber, maxSteps);
                    //单步执行
                    step();
                }
                //检查是否超出步骤限制
                if (currentStep >= maxSteps) {
                    if (this.state == AgentState.RUNNING) {
                        this.state = AgentState.FINISHED;
                        emitEvent(new AgentEvent("final", currentStep, "已完成部分：达到最大规划步数。", null, null));
                    }
                }
                sseEmitter.complete();
            } catch (Exception e) {
                this.state = AgentState.ERROR;
                log.error("error executing agent", e);
                try {
                    sseEmitter.send(new AgentEvent("error", currentStep,
                            "执行错误: " + e.getMessage(), null, null), MediaType.APPLICATION_JSON);
                    sseEmitter.complete();
                } catch (IOException ex) {
                    sseEmitter.completeWithError(ex);
                }
            } finally {
                //3.清理资源
                this.cleanUp();
                this.eventSink = null;
            }
        });

        //设置超时回调
        sseEmitter.onTimeout(()->{
            this.state = AgentState.ERROR;
            this.cleanUp();
            log.warn("SSE connection timed out");
        });

        //设置完成回调
        sseEmitter.onCompletion(()->{
            if(state == AgentState.RUNNING){
                this.state = AgentState.FINISHED;
            }
            this.cleanUp();
            log.info("SSE connection completed");
        });

        return sseEmitter;
    }


    /**
    * 定义单个步骤
    */
    public abstract String step();

    /**
     * 清理资源
     */
    protected void cleanUp(){
        //子类可以重写该方法来清理资源
    }

}
