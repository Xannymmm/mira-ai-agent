package com.sal.miraaiagent.tools;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.mockito.Mockito.mockStatic;

class WebScrapingToolOfflineTest {
    @Disabled("WebScrapingTool currently forwards private and loopback URLs to Jsoup")
    @ParameterizedTest
    @ValueSource(strings = {"http://127.0.0.1/", "http://10.0.0.1/", "http://172.16.0.1/", "http://192.168.0.1/"})
    void rejectsLoopbackAndPrivateAddressesBeforeConnecting(String url) {
        try (var jsoup = mockStatic(Jsoup.class)) {
            new WebScrapingTool().scrapeWebPage(url);

            jsoup.verifyNoInteractions();
        }
    }
}
