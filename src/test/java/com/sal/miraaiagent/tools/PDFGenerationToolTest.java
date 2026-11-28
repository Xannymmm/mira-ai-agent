package com.sal.miraaiagent.tools;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PDFGenerationToolTest {

    @Test
    void generatePDF() {
        PDFGenerationTool pdfGenerationTool = new PDFGenerationTool();
        String filename = "sample.pdf";
        String content = "这是用于测试 PDF 生成的示例文本。";
        String result = pdfGenerationTool.generatePDF(filename, content);
        Assertions.assertNotNull(result);
    }
}