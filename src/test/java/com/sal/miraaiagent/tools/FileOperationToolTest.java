package com.sal.miraaiagent.tools;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FileOperationToolTest {

    @Test
    void readFile() {
        FileOperationTool fileOperationTool = new FileOperationTool();
        String file = "编程导航.txt";
        String result = fileOperationTool.readFile(file);
        Assertions.assertNotNull(result);
    }

    @Test
    void writeFile() {
        FileOperationTool fileOperationTool = new FileOperationTool();
        String file = "编程导航.txt";
        String content = "编程交流社区";
        String result = fileOperationTool.writeFile(file, content);
        Assertions.assertNotNull(result);
    }
}