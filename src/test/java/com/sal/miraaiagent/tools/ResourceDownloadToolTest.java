package com.sal.miraaiagent.tools;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ResourceDownloadToolTest {

    @Test
    void downloadResource() {
        ResourceDownloadTool resourceDownloadTool = new ResourceDownloadTool();
        String url = "https://example.com/";
        String filename = "example.html";
        String result = resourceDownloadTool.downloadResource(url, filename);
        Assertions.assertNotNull(result);
    }
}