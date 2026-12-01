package mcptoai.mcp;

import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolCatalogFormatterTest {

    @Test
    void formatsRequiredAndOptionalParamsWithTypes() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", Map.of(
                "query", Map.of("type", "string", "description", "Read-only SQL query"),
                "limit", Map.of("type", "integer", "description", "Max rows")
        ));
        schema.put("required", List.of("query"));

        String args = ToolCatalogFormatter.formatArguments(schema);
        assertTrue(args.contains("query: string"), args);
        assertTrue(args.contains("limit?: integer") || args.contains("limit?:integer"), args);
        assertTrue(args.contains("Read-only SQL query"), args);
    }

    @Test
    void formatsToolLineWithEmptySchemaAsNoArgs() {
        McpSchema.Tool tool = McpSchema.Tool.builder()
                .name("database_info")
                .description("Return current database name")
                .inputSchema(Map.of("type", "object", "properties", Map.of()))
                .build();

        String line = ToolCatalogFormatter.formatOne(tool);
        assertTrue(line.startsWith("- database_info"), line);
        assertTrue(line.contains("()"), line);
        assertTrue(line.contains("Return current database name"), line);
    }

    @Test
    void formatEmptyList() {
        assertEquals("(no tools)", ToolCatalogFormatter.format(List.of()));
    }
}
