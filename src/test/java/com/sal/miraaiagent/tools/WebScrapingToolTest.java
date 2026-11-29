package com.sal.miraaiagent.tools;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("online")
class WebScrapingToolTest {

    @Test
    void scrapeWebPage(){
        WebScrapingTool webScrapingTool = new WebScrapingTool();
        String url = "https://example.com/";
        String result = webScrapingTool.scrapeWebPage(url);
        Assertions.assertNotNull(result);
    }
}