package mcptoai.chrome;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Minimal Chrome DevTools Protocol client over the remote-debugging HTTP/WebSocket API.
 */
public final class ChromeCdpClient implements AutoCloseable {

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final String debugBaseUrl;
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final ConcurrentHashMap<Integer, CompletableFuture<JsonNode>> pending = new ConcurrentHashMap<>();
    private final AtomicReference<WebSocket> socket = new AtomicReference<>();

    private String tabUrl;
    private String tabTitle;

    public ChromeCdpClient(String debugBaseUrl) {
        this.debugBaseUrl = debugBaseUrl.endsWith("/")
                ? debugBaseUrl.substring(0, debugBaseUrl.length() - 1)
                : debugBaseUrl;
    }

    public String tabUrl() {
        return tabUrl;
    }

    public String tabTitle() {
        return tabTitle;
    }

    public void connectToTab(String urlContains) throws Exception {
        TabInfo tab = selectTab(urlContains);
        this.tabUrl = tab.url();
        this.tabTitle = tab.title();

        CompletableFuture<WebSocket> open = new CompletableFuture<>();
        WebSocket ws = http.newWebSocketBuilder()
                .buildAsync(URI.create(tab.webSocketDebuggerUrl()), new Listener(open))
                .join();
        open.orTimeout(10, TimeUnit.SECONDS).join();
        socket.set(ws);

        send("Runtime.enable", mapper.createObjectNode());
        send("Page.enable", mapper.createObjectNode());
    }

    public JsonNode evaluate(String expression) throws Exception {
        ObjectNode params = mapper.createObjectNode();
        params.put("expression", expression);
        params.put("returnByValue", true);
        params.put("awaitPromise", true);
        JsonNode result = send("Runtime.evaluate", params);
        JsonNode exception = result.path("exceptionDetails");
        if (!exception.isMissingNode() && !exception.isNull()) {
            throw new IllegalStateException("JS error: " + exception);
        }
        return result.path("result").path("value");
    }

    public String evaluateString(String expression) throws Exception {
        JsonNode value = evaluate(expression);
        if (value == null || value.isNull()) {
            return "";
        }
        return value.isTextual() ? value.asText() : value.toString();
    }

    private JsonNode send(String method, ObjectNode params) throws Exception {
        WebSocket ws = Objects.requireNonNull(socket.get(), "CDP not connected");
        int id = nextId.getAndIncrement();
        CompletableFuture<JsonNode> future = new CompletableFuture<>();
        pending.put(id, future);

        ObjectNode msg = mapper.createObjectNode();
        msg.put("id", id);
        msg.put("method", method);
        msg.set("params", params);
        ws.sendText(mapper.writeValueAsString(msg), true);

        try {
            return future.get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            pending.remove(id);
            throw e;
        }
    }

    private TabInfo selectTab(String urlContains) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(debugBaseUrl + "/json/list"))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IOException(
                    "Cannot reach Chrome DevTools at " + debugBaseUrl
                            + ". Start Chrome with remote debugging, e.g.\n"
                            + "  chrome.exe --remote-debugging-port=9222 --user-data-dir=\"%TEMP%\\chrome-mcp-debug\"\n"
                            + "then open a chatgpt.com tab and retry.",
                    e);
        }
        if (response.statusCode() != 200) {
            throw new IOException("Chrome /json/list HTTP " + response.statusCode()
                    + ". Start Chrome with --remote-debugging-port=9222");
        }

        List<TabInfo> pages = new ArrayList<>();
        for (JsonNode node : mapper.readTree(response.body())) {
            if (!"page".equals(node.path("type").asText())) {
                continue;
            }
            String ws = node.path("webSocketDebuggerUrl").asText(null);
            if (ws == null || ws.isBlank()) {
                continue;
            }
            pages.add(new TabInfo(
                    node.path("title").asText(""),
                    node.path("url").asText(""),
                    ws
            ));
        }
        if (pages.isEmpty()) {
            throw new IllegalStateException("No debuggable page tabs found at " + debugBaseUrl);
        }

        if (urlContains != null && !urlContains.isBlank()) {
            return pages.stream()
                    .filter(t -> t.url().contains(urlContains) || t.title().contains(urlContains))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException(
                            "No tab matching '" + urlContains + "'. Open tabs: "
                                    + pages.stream().map(TabInfo::url).toList()));
        }

        // Prefer a non-chrome:// page; otherwise first page.
        return pages.stream()
                .filter(t -> !t.url().startsWith("chrome://") && !t.url().startsWith("devtools://"))
                .max(Comparator.comparingInt(t -> t.url().length()))
                .orElse(pages.getFirst());
    }

    @Override
    public void close() {
        WebSocket ws = socket.getAndSet(null);
        if (ws != null) {
            ws.sendClose(WebSocket.NORMAL_CLOSURE, "bye");
        }
        pending.values().forEach(f -> f.completeExceptionally(new IOException("CDP closed")));
        pending.clear();
    }

    private record TabInfo(String title, String url, String webSocketDebuggerUrl) {}

    private final class Listener implements WebSocket.Listener {
        private final CompletableFuture<WebSocket> open;
        private final StringBuilder buffer = new StringBuilder();

        private Listener(CompletableFuture<WebSocket> open) {
            this.open = open;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            open.complete(webSocket);
            WebSocket.Listener.super.onOpen(webSocket);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                String payload = buffer.toString();
                buffer.setLength(0);
                try {
                    JsonNode node = mapper.readTree(payload);
                    if (node.has("id")) {
                        int id = node.get("id").asInt();
                        CompletableFuture<JsonNode> future = pending.remove(id);
                        if (future != null) {
                            if (node.has("error")) {
                                future.completeExceptionally(new IllegalStateException(node.get("error").toString()));
                            } else {
                                future.complete(node.path("result"));
                            }
                        }
                    }
                } catch (Exception e) {
                    // ignore malformed frames
                }
            }
            return WebSocket.Listener.super.onText(webSocket, data, last);
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            open.completeExceptionally(error);
            pending.values().forEach(f -> f.completeExceptionally(error));
            pending.clear();
        }
    }
}
