package com.sal.miraaiagent.agent.model;

public record AgentEvent(String type, int step, String content, String tool, Object data) {}
