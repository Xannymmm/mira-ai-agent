package com.sal.miraaiagent.rag;

import jakarta.annotation.Resource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

@Tag("online")
@SpringBootTest
class TripDocumentLoaderTest {

    @Resource
    private TripDocumentLoader tripDocumentLoader;

    @Test
    void loadMarkdowns() {
        tripDocumentLoader.loadMarkdowns();
    }
}
