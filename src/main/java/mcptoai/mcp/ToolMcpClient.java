package mcptoai.mcp;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.spec.McpSchema;
import mcptoai.config.AppConfig;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Thin wrapper around the official Java MCP SDK (stdio transport).
 */
public final class ToolMcpClient implements AutoCloseable {

    private final McpSyncClient client;
    private final List<McpSchema.Tool> tools = new ArrayList<>();

    public ToolMcpClient(AppConfig.McpServerConfig config) {
        if (config.command == null || config.command.isBlank()) {
            throw new IllegalArgumentException("mcpServer.command is required");
        }

        ServerParameters.Builder params = ServerParameters.builder(config.command);
        if (config.args != null && !config.args.isEmpty()) {
            params.args(config.args);
        }
        if (config.env != null && !config.env.isEmpty()) {
            params.env(config.env);
        }

        McpJsonMapper jsonMapper = new JacksonMcpJsonMapper(JsonMapper.builder().build());
        StdioClientTransport transport = new StdioClientTransport(params.build(), jsonMapper);
        this.client = McpClient.sync(transport)
                .requestTimeout(Duration.ofSeconds(60))
                .build();
    }

    public void connect() {
        client.initialize();
        refreshTools();
    }

    public void refreshTools() {
        tools.clear();
        McpSchema.ListToolsResult listed = client.listTools();
        if (listed != null && listed.tools() != null) {
            tools.addAll(listed.tools());
        }
    }

    public List<McpSchema.Tool> tools() {
        return List.copyOf(tools);
    }

    public String toolCatalogText() {
        return ToolCatalogFormatter.format(tools);
    }

    public String callTool(String name, Map<String, Object> arguments) {
        Map<String, Object> args = arguments == null ? Map.of() : new LinkedHashMap<>(arguments);
        McpSchema.CallToolRequest request = McpSchema.CallToolRequest.builder()
                .name(name)
                .arguments(args)
                .build();
        McpSchema.CallToolResult result = client.callTool(request);
        return formatResult(result);
    }

    private static String formatResult(McpSchema.CallToolResult result) {
        if (result == null) {
            return "(empty result)";
        }
        StringBuilder sb = new StringBuilder();
        if (Boolean.TRUE.equals(result.isError())) {
            sb.append("[MCP ERROR]\n");
        }
        List<McpSchema.Content> content = result.content();
        if (content == null || content.isEmpty()) {
            sb.append("(no content)");
            return sb.toString();
        }
        for (McpSchema.Content part : content) {
            if (part instanceof McpSchema.TextContent text) {
                if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != '\n') {
                    sb.append('\n');
                }
                sb.append(text.text() == null ? "" : text.text());
            } else {
                if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != '\n') {
                    sb.append('\n');
                }
                sb.append(part.toString());
            }
        }
        return sb.toString().trim();
    }

    @Override
    public void close() {
        try {
            client.closeGracefully();
        } catch (Exception ignored) {
            try {
                client.close();
            } catch (Exception ignoredAgain) {
                // best effort
            }
        }
    }
}
