package mcptoai.mcp;

import io.modelcontextprotocol.spec.McpSchema;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Formats MCP tool list + JSON Schema {@code inputSchema} for an AI chat system prompt.
 */
public final class ToolCatalogFormatter {

    private ToolCatalogFormatter() {
    }

    public static String format(Collection<McpSchema.Tool> tools) {
        if (tools == null || tools.isEmpty()) {
            return "(no tools)";
        }
        return tools.stream()
                .map(ToolCatalogFormatter::formatOne)
                .collect(Collectors.joining("\n"));
    }

    static String formatOne(McpSchema.Tool tool) {
        String desc = tool.description() == null ? "" : tool.description().replace('\n', ' ').trim();
        String args = formatArguments(tool.inputSchema());
        StringBuilder line = new StringBuilder("- ").append(tool.name());
        if (!args.isBlank()) {
            line.append(' ').append(args);
        } else {
            line.append("()");
        }
        if (!desc.isBlank()) {
            line.append(" — ").append(desc);
        }
        return line.toString();
    }

    /**
     * Renders {@code inputSchema.properties} as {@code {name: type, name?: type, ...}}.
     * Optional params get a trailing {@code ?}; required ones do not.
     */
    @SuppressWarnings("unchecked")
    static String formatArguments(Map<String, Object> inputSchema) {
        if (inputSchema == null || inputSchema.isEmpty()) {
            return "()";
        }
        Object propsObj = inputSchema.get("properties");
        if (!(propsObj instanceof Map<?, ?> props) || props.isEmpty()) {
            return "()";
        }

        Set<String> required = new LinkedHashSet<>();
        Object reqObj = inputSchema.get("required");
        if (reqObj instanceof Collection<?> reqCol) {
            for (Object r : reqCol) {
                if (r != null) {
                    required.add(String.valueOf(r));
                }
            }
        }

        List<String> parts = new ArrayList<>();
        for (Map.Entry<?, ?> e : props.entrySet()) {
            String name = String.valueOf(e.getKey());
            String type = schemaType(e.getValue());
            String desc = schemaDescription(e.getValue());
            boolean opt = !required.contains(name);
            StringBuilder part = new StringBuilder(name);
            if (opt) {
                part.append('?');
            }
            part.append(": ").append(type);
            if (desc != null && !desc.isBlank()) {
                part.append(" /* ").append(desc.replace('\n', ' ').trim()).append(" */");
            }
            parts.add(part.toString());
        }
        return "{" + String.join(", ", parts) + "}";
    }

    @SuppressWarnings("unchecked")
    private static String schemaType(Object schema) {
        if (!(schema instanceof Map<?, ?> map)) {
            return "any";
        }
        Object type = map.get("type");
        if (type == null) {
            return "any";
        }
        if (type instanceof Collection<?> alts) {
            return alts.stream().map(String::valueOf).collect(Collectors.joining("|"));
        }
        return String.valueOf(type);
    }

    private static String schemaDescription(Object schema) {
        if (!(schema instanceof Map<?, ?> map)) {
            return null;
        }
        Object d = map.get("description");
        return d == null ? null : String.valueOf(d);
    }
}
