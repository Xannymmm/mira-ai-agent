package com.sal.miraaiagent.agent.model;

import jakarta.annotation.Resource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

@Tag("online")
@SpringBootTest
class TripManusTest {

    @Resource
    private TripManus tripManus;

    @Test
    public void run(){
        String userPrompt = """  
                请为我规划杭州 1 天游览行程，偏好人文和美食，步行与公共交通为主。""";
        String answer = tripManus.run(userPrompt);
        Assertions.assertNotNull(answer);
    }

}
