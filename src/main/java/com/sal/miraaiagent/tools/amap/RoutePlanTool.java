package com.sal.miraaiagent.tools.amap;

import cn.hutool.json.JSONUtil;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

public class RoutePlanTool {
    private final AmapClient amapClient;

    public RoutePlanTool(AmapClient amapClient) { this.amapClient = amapClient; }

    @Tool(description = "查询高德两点间真实路线、距离和耗时。必须传入坐标与 driving/transit/walking/bicycling 方式；不要自行估算耗时。公交方式必须提供城市。")
    public String planRoute(@ToolParam(description = "起点经度,纬度") String origin,
                            @ToolParam(description = "终点经度,纬度") String destination,
                            @ToolParam(description = "交通方式：driving、transit、walking 或 bicycling") String mode,
                            @ToolParam(description = "城市名称/城市编码，公交必填") String city) {
        try {
            return amapClient.route(origin, destination, mode, city).toString();
        } catch (Exception e) {
            return JSONUtil.createObj().set("error", e.getMessage()).toString();
        }
    }
}
