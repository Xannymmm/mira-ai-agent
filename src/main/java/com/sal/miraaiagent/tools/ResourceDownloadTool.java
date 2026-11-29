package com.sal.miraaiagent.tools;

import com.sal.miraaiagent.constant.FileConstant;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public class ResourceDownloadTool {
    private final PublicUrlClient urlClient;
    private final Path downloadDirectory;

    public ResourceDownloadTool() {
        this(PublicUrlClient.DEFAULT, Path.of(FileConstant.FILE_SAVE_DIR, "download"));
    }

    ResourceDownloadTool(PublicUrlClient urlClient, Path downloadDirectory) {
        this.urlClient = urlClient;
        this.downloadDirectory = downloadDirectory;
    }

    @Tool(description = "Download a resource from a given URL")
    public String downloadResource(@ToolParam(description = "URL of the resource to download") String url, @ToolParam(description = "Name of the file to save the downloaded resource") String fileName) {
        try (var response = urlClient.get(url)) {
            Path filePath = Path.of(downloadDirectory.toString(), fileName);
            Path parent = filePath.toAbsolutePath().getParent();
            Files.createDirectories(parent);
            Path temporaryFile = Files.createTempFile(parent, "download-", ".tmp");
            try {
                Files.copy(response.body().byteStream(), temporaryFile, StandardCopyOption.REPLACE_EXISTING);
                Files.move(temporaryFile, filePath, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporaryFile);
            }
            return "Resource downloaded successfully to: " + filePath;
        } catch (Exception e) {
            return "Error downloading resource: " + e.getMessage();
        }
    }
}
