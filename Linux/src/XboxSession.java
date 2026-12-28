import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

/**
 * Your membership of a friend's Xbox multiplayer session. Bedrock only lets you into the world after you joined
 * this session and the host answered with a one-time code (the "nonce") that has to be sent along when logging in.
 */
final class XboxSession implements WebSocket.Listener {
    private final HttpClient http = HttpClient.newHttpClient();
    private final CompletableFuture<String> connectionId = new CompletableFuture<>();
    private final StringBuilder message = new StringBuilder();
    private final String authorization;
    private final String sessionUrl;
    private WebSocket socket;
    private boolean joined;
    private String nonce = "";

    private XboxSession(String authorization, String sessionUrl) {
        this.authorization = authorization;
        this.sessionUrl = sessionUrl;
    }

    static XboxSession join(String authorization, String xuid, String handle, String sessionUrl) throws Exception {
        XboxSession session = new XboxSession(authorization, sessionUrl);
        try {
            session.enter(xuid, handle);
        } catch (Exception e) {
            session.leave();
            throw e;
        }
        return session;
    }

    /** Empty when the host did not hand out a code. */
    String nonce() {
        return nonce;
    }

    private void enter(String xuid, String handle) throws Exception {
        // Xbox wants to see an open live connection behind every session member.
        socket = http.newWebSocketBuilder()
                .header("Authorization", authorization)
                .buildAsync(URI.create("wss://rta.xboxlive.com/connect"), this)
                .get(15, TimeUnit.SECONDS);
        socket.sendText("[1,1,\"https://sessiondirectory.xboxlive.com/connections/\"]", true);
        String connection = connectionId.get(15, TimeUnit.SECONDS);

        send("PUT", "https://sessiondirectory.xboxlive.com/handles/" + handle + "/session",
                joinBody(xuid, connection, UUID.randomUUID().toString().toUpperCase(Locale.ROOT)));
        joined = true;

        for (int attempt = 0; attempt < 30 && nonce.isEmpty(); attempt++) {
            Thread.sleep(500);
            nonce = readNonce(send("GET", sessionUrl, null), xuid);
        }
    }

    static String joinBody(String xuid, String connection, String subscriptionId) {
        JsonObject constants = new JsonObject();
        constants.addProperty("xuid", xuid);
        constants.addProperty("initialize", true);

        JsonObject subscription = new JsonObject();
        subscription.addProperty("id", subscriptionId);
        var changes = new com.google.gson.JsonArray();
        changes.add("everything");
        subscription.add("changeTypes", changes);

        JsonObject properties = new JsonObject();
        properties.addProperty("active", true);
        properties.addProperty("connection", connection);
        properties.add("subscription", subscription);

        JsonObject me = new JsonObject();
        me.add("constants", wrap("system", constants));
        me.add("properties", wrap("system", properties));
        return wrap("members", wrap("me", me)).toString();
    }

    private static JsonObject wrap(String key, JsonElement value) {
        JsonObject object = new JsonObject();
        object.add(key, value);
        return object;
    }

    static String readNonce(String document, String xuid) {
        JsonElement value = JsonParser.parseString(document);
        for (String key : new String[]{"properties", "custom", "nonces", xuid}) {
            if (value == null || !value.isJsonObject()) return "";
            value = value.getAsJsonObject().get(key);
        }
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    private String send(String method, String url, String body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", authorization)
                .header("Content-Type", "application/json")
                .header("x-xbl-contract-version", "107")
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            String detail = response.body().length() > 200 ? response.body().substring(0, 200) : response.body();
            throw new IOException("Xbox returned error " + response.statusCode() + " while joining. " + detail);
        }
        return response.body();
    }

    /** Best effort: Xbox also drops members on its own once their live connection is gone. */
    void leave() {
        if (joined) {
            joined = false;
            try {
                send("PUT", sessionUrl, "{\"members\":{\"me\":null}}");
            } catch (IOException ignored) {
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (socket != null) socket.abort();
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        message.append(data);
        if (last) {
            read(message.toString());
            message.setLength(0);
        }
        webSocket.request(1);
        return null;
    }

    // Answer to the subscription: [1, 1, status, subscription, {"ConnectionId": "..."}]
    private void read(String text) {
        if (connectionId.isDone()) return;
        try {
            var parts = JsonParser.parseString(text).getAsJsonArray();
            if (parts.get(0).getAsInt() != 1) return;
            connectionId.complete(parts.get(4).getAsJsonObject().get("ConnectionId").getAsString());
        } catch (RuntimeException e) {
            connectionId.completeExceptionally(new IOException("Unexpected answer from Xbox: " + text));
        }
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        connectionId.completeExceptionally(error);
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int status, String reason) {
        connectionId.completeExceptionally(new IOException("Xbox closed the connection (" + status + ")"));
        return null;
    }
}
