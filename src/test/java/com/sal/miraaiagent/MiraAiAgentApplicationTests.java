package com.sal.miraaiagent;

import com.sal.miraaiagent.app.TripApp;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.UUID;

@Tag("online")
@SpringBootTest
class MiraAiAgentApplicationTests {

    @Autowired
    private TripApp tripApp;

    @Disabled
    @Test
    void testChat() {
        String chatId = UUID.randomUUID().toString();
        String answer = tripApp.doChat("我想去杭州旅行", chatId);
        answer = tripApp.doChat("计划三天，偏好人文和美食", chatId);
        Assertions.assertNotNull(answer);
    }

}
