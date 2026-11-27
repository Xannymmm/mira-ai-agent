package com.sal.miraaiagent.demo.rag;

import jakarta.annotation.Resource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.ai.rag.Query;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

@SpringBootTest
class MultiQueryExpanderDemoTest {

    @Resource
    private MultiQueryExpanderDemo multiQueryExpanderDemo;

    @Test
    void expander() {
        List<Query> queries = multiQueryExpanderDemo.expander("啥是程序员鱼皮啊啊啊啊，请告诉我哈哈哈哈");
        Assertions.assertNotNull(queries);
    }
}