package com.sal.miraaiagent.tools;

import com.sal.miraaiagent.tools.amap.AmapClient;
import com.sal.miraaiagent.tools.amap.GeocodeTool;
import com.sal.miraaiagent.tools.amap.MeetingPointTool;
import com.sal.miraaiagent.tools.amap.PoiSearchTool;
import com.sal.miraaiagent.tools.amap.RoutePlanTool;
import com.sal.miraaiagent.tools.amap.RouteOptimizeTool;
import com.sal.miraaiagent.tools.amap.WeatherTool;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbacks;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ToolRegistration {

    @Value("${search-api.api-key}")
    private String searchApiKey;

    @Bean
    public ToolCallback[] allTools() {
        FileOperationTool fileOperationTool = new FileOperationTool();
        WebSearchTool webSearchTool = new WebSearchTool(searchApiKey);
        WebScrapingTool webScrapingTool = new WebScrapingTool();
        ResourceDownloadTool resourceDownloadTool = new ResourceDownloadTool();
        TerminalOperationTool terminalOperationTool = new TerminalOperationTool();
        PDFGenerationTool pdfGenerationTool = new PDFGenerationTool();
        return ToolCallbacks.from(
                fileOperationTool,
                webSearchTool,
                webScrapingTool,
                resourceDownloadTool,
                terminalOperationTool,
                pdfGenerationTool
        );
    }

    /** Dedicated tool set for TripManus; does not expose arbitrary terminal commands. */
    @Bean
    public AmapClient amapClient(@Value("${amap.web-key:}") String amapWebKey,
                                 @Value("${amap.base-url:https://restapi.amap.com}") String amapBaseUrl,
                                 @Value("${amap.timeout-ms:5000}") int timeoutMs,
                                 @Value("${trip.amap.route-cache-ttl-seconds:600}") int cacheTtlSeconds,
                                 @Value("${trip.amap.max-concurrent-requests:8}") int maxConcurrentRequests,
                                 @Value("${trip.amap.min-request-interval-ms:1000}") int minRequestIntervalMs) {
        return new AmapClient(amapWebKey, amapBaseUrl, timeoutMs, cacheTtlSeconds,
                maxConcurrentRequests, minRequestIntervalMs);
    }

    @Bean
    public ToolCallback[] tripTools(AmapClient amapClient,
                                   MeetingPointTool meetingPointTool,
                                   @Value("${search-api.api-key}") String searchKey) {
        return ToolCallbacks.from(
                new GeocodeTool(amapClient),
                new RoutePlanTool(amapClient),
                new PoiSearchTool(amapClient),
                meetingPointTool,
                new WeatherTool(amapClient),
                new RouteOptimizeTool(amapClient),
                new WebSearchTool(searchKey),
                new WebScrapingTool(),
                new ResourceDownloadTool(),
                new PDFGenerationTool(),
                new FileOperationTool(),
                new TerminateTool()
        );
    }


}
