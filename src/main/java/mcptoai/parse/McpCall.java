package mcptoai.parse;

import java.util.Collections;
import java.util.Map;

/**
 * A single tool invocation requested by the AI chat.
 */
public record McpCall(String id, String name, Map<String, Object> arguments, String rawBlock) {

    public McpCall {
        arguments = arguments == null ? Map.of() : Collections.unmodifiableMap(arguments);
    }
}
