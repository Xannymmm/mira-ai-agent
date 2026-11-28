package com.sal.miraaiagent.tools;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FileOperationToolTest {

    @Test
    void readFile() {
        FileOperationTool fileOperationTool = new FileOperationTool();
        String file = "sample.txt";
        String result = fileOperationTool.readFile(file);
        Assertions.assertNotNull(result);
    }

    @Test
    void writeFile() {
        FileOperationTool fileOperationTool = new FileOperationTool();
        String file = "sample.txt";
        String content = "这是用于测试文件读写的示例文本。";
        String result = fileOperationTool.writeFile(file, content);
        Assertions.assertNotNull(result);
    }
}