package mcptoai.parse;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts MCP tool calls from AI chat text.
 *
 * <pre>
 * &lt;mcp_call&gt;
 * {"name":"tool_name","arguments":{"key":"value"}}
 * &lt;/mcp_call&gt;
 * </pre>
 *
 * Also accepts optional {@code id} and the alias key {@code tool} for {@code name}.
 */
public final class McpCallParser {

    private static final Pattern BLOCK = Pattern.compile(
            "<mcp_call\\b[^>]*>(.*?)</mcp_call>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private final ObjectMapper mapper = new ObjectMapper();

    public List<McpCall> parse(String pageText) {
        if (pageText == null || pageText.isBlank()) {
            return List.of();
        }

        List<McpCall> calls = new ArrayList<>();
        Matcher matcher = BLOCK.matcher(pageText);
        while (matcher.find()) {
            String body = matcher.group(1).trim();
            if (body.isEmpty()) {
                continue;
            }
            try {
                calls.add(parseBody(body, matcher.group(0)));
            } catch (Exception ignored) {
                // Incomplete / malformed JSON while the model is still typing — skip until valid.
            }
        }
        return calls;
    }

    private McpCall parseBody(String body, String rawBlock) throws Exception {
        // Strip accidental markdown fences inside the tag.
        String json = body
                .replaceAll("^```(?:json)?\\s*", "")
                .replaceAll("\\s*```$", "")
                .trim();

        JsonNode node = mapper.readTree(json);
        String name = textOrNull(node, "name");
        if (name == null || name.isBlank()) {
            name = textOrNull(node, "tool");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("missing tool name");
        }

        Map<String, Object> arguments = Map.of();
        if (node.has("arguments") && node.get("arguments").isObject()) {
            arguments = mapper.convertValue(node.get("arguments"), new TypeReference<>() {});
        } else if (node.has("args") && node.get("args").isObject()) {
            arguments = mapper.convertValue(node.get("args"), new TypeReference<>() {});
        } else if (node.has("parameters") && node.get("parameters").isObject()) {
            arguments = mapper.convertValue(node.get("parameters"), new TypeReference<>() {});
        }

        String id = textOrNull(node, "id");
        if (id == null || id.isBlank()) {
            id = sha256(rawBlock);
        }

        return new McpCall(id, name.trim(), new LinkedHashMap<>(arguments), rawBlock);
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    public static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            return Integer.toHexString(value.hashCode());
        }
    }
}
