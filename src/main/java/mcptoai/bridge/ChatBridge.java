package mcptoai.bridge;

import mcptoai.chrome.ChatPage;
import mcptoai.chrome.ChromeCdpClient;
import mcptoai.config.AppConfig;
import mcptoai.mcp.ToolMcpClient;
import mcptoai.parse.McpCall;
import mcptoai.parse.McpCallParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Polls the AI chat tab, executes discovered {@code <mcp_call>} blocks against MCP, and posts results back.
 */
public final class ChatBridge implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(ChatBridge.class);

    private final AppConfig config;
    private final ChromeCdpClient chrome;
    private final ChatPage chatPage;
    private final ToolMcpClient mcp;
    private final McpCallParser parser = new McpCallParser();
    private final Set<String> processedIds = new HashSet<>();
    private volatile boolean running = true;

    public ChatBridge(AppConfig config) {
        this.config = config;
        this.chrome = new ChromeCdpClient(config.chromeDebugUrl);
        this.chatPage = new ChatPage(chrome, config.chat);
        this.mcp = new ToolMcpClient(config.mcpServer);
    }

    public void start() throws Exception {
        log.info("Connecting to MCP server: {} {}", config.mcpServer.command, config.mcpServer.args);
        mcp.connect();
        log.info("MCP tools ({}):\n{}", mcp.tools().size(), mcp.toolCatalogText());

        log.info("Connecting to Chrome at {}", config.chromeDebugUrl);
        chrome.connectToTab(config.tabUrlContains);
        log.info("Watching tab: {} ({})", chrome.tabTitle(), chrome.tabUrl());

        // Seed already-present calls so we don't replay history on startup.
        seedExistingCalls();

        if (config.injectToolCatalogOnStart) {
            String catalog = buildCatalogMessage();
            log.info("Injecting tool catalog into chat");
            if (!chatPage.sendMessage(catalog)) {
                log.warn("Could not find chat input — adjust chat.inputSelector in config");
            } else {
                // Don't treat our own catalog message as something to reprocess.
                Thread.sleep(500);
                seedExistingCalls();
            }
        }

        log.info("Bridge running. AI should emit tool calls as:\n{}", exampleCall());
        runLoop();
    }

    private void runLoop() throws Exception {
        while (running) {
            try {
                tick();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.warn("Poll cycle failed: {}", e.toString());
            }
            Thread.sleep(Math.max(300, config.pollIntervalMs));
        }
    }

    private void tick() throws Exception {
        String text = chatPage.readVisibleText();
        List<McpCall> calls = parser.parse(text);
        for (McpCall call : calls) {
            if (!processedIds.add(call.id())) {
                continue;
            }
            log.info("Executing MCP tool '{}' (id={})", call.name(), shortId(call.id()));
            String result;
            try {
                result = mcp.callTool(call.name(), call.arguments());
            } catch (Exception e) {
                log.error("Tool '{}' failed: {}", call.name(), e.toString());
                result = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            String reply = formatResultMessage(call, result);
            boolean sent = chatPage.sendMessage(reply);
            if (!sent) {
                log.warn("Tool ran but reply was not sent — check chat.inputSelector");
                processedIds.remove(call.id());
            } else {
                log.info("Posted result for '{}' ({} chars)", call.name(), result.length());
                // Avoid re-detecting the same block while the page catches up.
                Thread.sleep(800);
                seedExistingCalls();
            }
        }
    }

    private void seedExistingCalls() throws Exception {
        for (McpCall call : parser.parse(chatPage.readVisibleText())) {
            processedIds.add(call.id());
        }
    }

    private String buildCatalogMessage() {
        String intro = config.mcpServer.catalogIntro == null ? "" : config.mcpServer.catalogIntro.trim();
        String body = """
                Формат вызова (ключи в arguments должны точно совпадать с именами параметров инструмента):
                <mcp_call>
                {"name":"ИМЯ_ИНСТРУМЕНТА","arguments":{"имяПараметра":"значение"}}
                </mcp_call>

                Пример:
                <mcp_call>
                {"name":"execute_query","arguments":{"query":"SELECT 1"}}
                </mcp_call>

                Доступные инструменты (имя {параметр: тип, необязательныйПараметр?: тип} — описание):
                %s

                Никак не отвечай на это сообщение. Просто имей в виду эту информацию для дальнейших рассуждений.
                """.formatted(mcp.toolCatalogText()).trim();
        if (intro.isEmpty()) {
            return body;
        }
        return intro + "\n\n" + body;
    }

    private static String formatResultMessage(McpCall call, String result) {
        return """
                <mcp_result name="%s">
                %s
                </mcp_result>
                """.formatted(call.name(), result == null ? "" : result).trim();
    }

    private static String exampleCall() {
        return """
                <mcp_call>
                {"name":"echo","arguments":{"message":"hello"}}
                </mcp_call>
                """;
    }

    private static String shortId(String id) {
        return id.length() <= 12 ? id : id.substring(0, 12);
    }

    public void stop() {
        running = false;
    }

    @Override
    public void close() {
        stop();
        try {
            mcp.close();
        } catch (Exception ignored) {
        }
        try {
            chrome.close();
        } catch (Exception ignored) {
        }
    }
}
