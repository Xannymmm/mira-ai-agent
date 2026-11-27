package com.sal.miraaiagent.tools;

import cn.hutool.core.io.FileUtil;
import com.sal.miraaiagent.constant.FileConstant;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

public class FileOperationTool {

    private final String FILE_DIR = FileConstant.FILE_SAVE_DIR + "/file";

    @Tool(description = "Read content from a file")
    public String readFile(@ToolParam(description = "Name of the file to be read") String filename){
        String path = FILE_DIR + "/" + filename;
        try {
            return FileUtil.readUtf8String(path);
        } catch (Exception e) {
            return "Error reading the file" + e.getMessage();
        }
    }

    @Tool(description = "Write content to a file")
    public String writeFile(@ToolParam(description = "Name of the file to write")String filename,
                            @ToolParam(description = "Content to write in the file")String content){
        String path = FILE_DIR + "/" + filename;
        try {
            FileUtil.mkdir(FILE_DIR);
            FileUtil.writeUtf8String(content, path);
            return "The file was written successfully to" + path;
        } catch (Exception e) {
            return "Error writing to the file" + e.getMessage();
        }

    }
}
