package com.sal.miraaiagent.rag;

import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class TripDocumentLoaderTest {

    @Resource
    private TripDocumentLoader tripDocumentLoader;

    @Test
    void loadMarkdowns() {
        tripDocumentLoader.loadMarkdowns();
    }
}
