package mcptoai.parse;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpCallParserTest {

    private final McpCallParser parser = new McpCallParser();

    @Test
    void parsesNamedCallWithArguments() {
        String text = """
                Some AI prose...
                <mcp_call>
                {"name":"echo","arguments":{"message":"hi"}}
                </mcp_call>
                """;

        List<McpCall> calls = parser.parse(text);
        assertEquals(1, calls.size());
        assertEquals("echo", calls.getFirst().name());
        assertEquals("hi", calls.getFirst().arguments().get("message"));
    }

    @Test
    void acceptsToolAliasAndSkipsIncompleteJson() {
        String text = """
                <mcp_call>
                {"tool":"list_files","args":{"path":"."}}
                </mcp_call>
                <mcp_call>
                {"name":"broken"
                """;

        List<McpCall> calls = parser.parse(text);
        assertEquals(1, calls.size());
        assertEquals("list_files", calls.getFirst().name());
        assertEquals(".", calls.getFirst().arguments().get("path"));
        assertTrue(calls.getFirst().id().length() > 8);
    }
}
