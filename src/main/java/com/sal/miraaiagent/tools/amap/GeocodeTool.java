package com.sal.miraaiagent.tools.amap;

import cn.hutool.json.JSONUtil;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

public class GeocodeTool {
    private final AmapClient amapClient;

    public GeocodeTool(AmapClient amapClient) { this.amapClient = amapClient; }

    @Tool(description = "将用户明确提供的国内地址转换为高德坐标。地址不清楚或返回多个候选时应请用户确认；不要猜测坐标。")
    public String geocode(@ToolParam(description = "详细地址") String address,
                          @ToolParam(description = "城市名称，可为空") String city) {
        try {
            return amapClient.geocode(address, city).toString();
        } catch (Exception e) {
            return JSONUtil.createObj().set("error", e.getMessage()).toString();
        }
    }
}
