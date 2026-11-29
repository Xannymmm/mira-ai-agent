package com.sal.miraaiagent.tools;

import okhttp3.MediaType;
import org.jsoup.Jsoup;
import org.jsoup.parser.Parser;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;

/**
 * 网页抓取工具
 */

public class WebScrapingTool {
    private static final int MAX_BODY_BYTES = 2 * 1024 * 1024;
    private final PublicUrlClient urlClient;

    public WebScrapingTool() {
        this(PublicUrlClient.DEFAULT);
    }

    WebScrapingTool(PublicUrlClient urlClient) {
        this.urlClient = urlClient;
    }

    @Tool(description = "Scrape the content of a web page")
    public String scrapeWebPage(@ToolParam(description = "URL of the web page to scrape") String url) {
        try (var response = urlClient.get(url)) {
            var body = response.body();
            MediaType contentType = body.contentType();
            boolean xml = contentType != null
                    && (contentType.subtype().equals("xml") || contentType.subtype().endsWith("+xml"));
            if (contentType != null && !contentType.type().equals("text") && !xml) {
                throw new IOException("Response is not HTML or XML");
            }
            Charset charset = contentType == null ? null : contentType.charset();
            String charsetName = charset == null ? null : charset.name();
            byte[] bytes = body.byteStream().readNBytes(MAX_BODY_BYTES);
            return Jsoup.parse(new ByteArrayInputStream(bytes), charsetName, response.request().url().toString(),
                    xml ? Parser.xmlParser() : Parser.htmlParser()).html();
        } catch (Exception e) {
            return "Error scraping the content of a web page: " + e.getMessage();
        }
    }
}
