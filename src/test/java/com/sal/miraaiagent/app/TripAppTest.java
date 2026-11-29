package com.sal.miraaiagent.app;

import jakarta.annotation.Resource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.UUID;

@Tag("online")
@SpringBootTest
class TripAppTest {

    @Resource
    private TripApp tripApp;

    @Test
    void doChat() {
    }

    @Test
    void dochatWithRag() {
        String chatId = UUID.randomUUID().toString();
        String message = "杭州有哪些适合周末游览的人文景点？";
        String answer = tripApp.doChatWithRag(message, chatId);
        Assertions.assertNotNull(answer);
    }

    @Test
    void doChatWithTools() {
        // 测试联网搜索问题的答案
        testMessage("周末去上海旅行，推荐几个适合步行游览的地点");

        // 测试网页抓取：旅行攻略
        testMessage("查找杭州周末旅行攻略并总结适合步行游览的区域");

        // 测试资源下载：图片下载
        testMessage("下载一张上海旅行相关图片作为行程配图");

        // 测试文件操作：保存行程摘要
        testMessage("把杭州一日游行程摘要保存为文件");

        // 测试 PDF 生成
        testMessage("生成一份杭州一日游计划 PDF，包含景点、交通和用餐安排");
    }

    private void testMessage(String message) {
        String chatId = UUID.randomUUID().toString();
        String answer = tripApp.doChatWithTools(message, chatId);
        Assertions.assertNotNull(answer);
    }

    @Test
    void doChatWithMcp() {
        String chatId = UUID.randomUUID().toString();
        //测试图片搜索 MCP
        String message = "帮我搜索杭州旅行景点的图片";
        String answer = tripApp.doChatWithMcp(message, chatId);
        Assertions.assertNotNull(answer);
    }
}
