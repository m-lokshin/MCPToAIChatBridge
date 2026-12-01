package mcptoai.config;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public class AppConfig {

    public String chromeDebugUrl = "http://127.0.0.1:9222";
    public String tabUrlContains = "";
    public long pollIntervalMs = 1500;
    public boolean injectToolCatalogOnStart = true;
    public ChatConfig chat = new ChatConfig();
    public McpServerConfig mcpServer = new McpServerConfig();

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ChatConfig {
        public String pageTextSelector = "body";
        public String inputSelector =
                "#prompt-textarea, textarea[data-id], div[contenteditable='true'], textarea";
        public boolean submitWithEnter = true;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class McpServerConfig {
        public String command = "npx";
        public List<String> args = new ArrayList<>();
        public Map<String, String> env = new HashMap<>();
        /** Intro line prepended to the tool catalog injected into the chat. */
        public String catalogIntro =
                "Если тебе понадобится в дальнейшем информация о БД, то спрашивай меня как будто я MCP-сервер в формате ниже. Не переспрашивай сейчас о корректности формата.";
    }

    public static AppConfig load(Path path) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        if (path == null || !Files.exists(path)) {
            AppConfig defaults = new AppConfig();
            defaults.mcpServer.args = List.of("-y", "@modelcontextprotocol/server-everything");
            return defaults;
        }
        return mapper.readValue(Files.readString(path), AppConfig.class);
    }
}
