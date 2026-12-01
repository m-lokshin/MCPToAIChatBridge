package mcptoai;

import mcptoai.bridge.ChatBridge;
import mcptoai.config.AppConfig;

import java.nio.file.Path;

/**
 * Entry point: connect Chrome (CDP) + MCP server, bridge AI chat tool calls.
 *
 * Usage:
 *   ./gradlew run --args="config.json"
 *   java -jar build/libs/mcp-to-ai-chat-bridge-1.0.0.jar [config.json]
 *
 * Chrome must be started with remote debugging, e.g.:
 *   chrome.exe --remote-debugging-port=9222
 */
public final class Main {

    public static void main(String[] args) throws Exception {
        Path configPath = args.length > 0 ? Path.of(args[0]) : Path.of("config.json");
        AppConfig config = AppConfig.load(configPath);

        System.out.println("MCP ↔ AI Chat Bridge");
        System.out.println("Config: " + (configPath.toFile().exists() ? configPath.toAbsolutePath() : "(defaults)"));
        System.out.println("Chrome: " + config.chromeDebugUrl);
        System.out.println("MCP:    " + config.mcpServer.command + " " + String.join(" ", config.mcpServer.args));
        System.out.println();

        try (ChatBridge bridge = new ChatBridge(config)) {
            Runtime.getRuntime().addShutdownHook(new Thread(bridge::close));
            bridge.start();
        }
    }
}
