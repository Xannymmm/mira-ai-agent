package com.sal.miraaiagent.tools.amap;

import cn.hutool.json.JSONUtil;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

public class PoiSearchTool {
    private final AmapClient amapClient;

    public PoiSearchTool(AmapClient amapClient) { this.amapClient = amapClient; }

    @Tool(description = "按坐标、半径和关键词搜索附近高德 POI。用于发现真实地点；没有返回的评分、价格或营业时间不得补造。")
    public String searchNearby(@ToolParam(description = "中心点经度,纬度") String location,
                               @ToolParam(description = "搜索半径，单位米") int radius,
                               @ToolParam(description = "关键词，可为空") String keywords,
                               @ToolParam(description = "高德 POI 分类码，可为空") String types,
                               @ToolParam(description = "返回条数，最多25") int pageSize) {
        try {
            return amapClient.searchPoi(location, radius, keywords, types, pageSize).toString();
        } catch (Exception e) {
            return JSONUtil.createObj().set("error", e.getMessage()).toString();
        }
    }
}
