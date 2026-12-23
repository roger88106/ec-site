package com.ecsite.module.payment.support;

import com.stripe.StripeClient;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stripe の API のスタブ
 *
 * <p>Stripe の API の代わりに立てる、手元の HTTP サーバー。sandbox で記録した応答の形（必要な項目だけ）を返す。
 * 返す応答はテストが決め、決めていないリクエストには 404（resource_missing）を返す。
 */
public final class StripeApiStub implements AutoCloseable {

    /**
     * パス（メソッドとパス）→ 返す応答
     */
    private final Map<String, Response> responses = new ConcurrentHashMap<>();

    /**
     * パス → 次に 1 回だけ返す応答（先頭から順に使い、空になったら {@link #responses} の応答を返す）
     */
    private final Map<String, Queue<Response>> queuedResponses = new ConcurrentHashMap<>();

    /**
     * 受けたリクエスト（受けた順）
     */
    private final List<Request> requests = new CopyOnWriteArrayList<>();

    /**
     * 手元の HTTP サーバー
     */
    private final HttpServer server;

    /**
     * 空いているポートでサーバーを立てる。
     *
     * @throws IOException サーバーを立てられない
     */
    public StripeApiStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            var key = exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
            var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            var query = exchange.getRequestURI().getRawQuery();
            requests.add(new Request(key, URLDecoder.decode(body, StandardCharsets.UTF_8),
                    exchange.getRequestHeaders().getFirst("Idempotency-Key"),
                    query == null ? "" : URLDecoder.decode(query, StandardCharsets.UTF_8)));
            var queued = queuedResponses.get(key);
            var next = queued == null ? null : queued.poll();
            var response = next != null ? next
                    : responses.getOrDefault(key, new Response(404, error("invalid_request_error", "resource_missing")));
            var bytes = response.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(response.status(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    /**
     * リクエストに返す応答を決める。
     *
     * @param key    メソッドとパス（例：{@code POST /v1/refunds}）
     * @param status HTTP の状態
     * @param body   本文
     */
    public void respond(String key, int status, String body) {
        responses.put(key, new Response(status, body));
    }

    /**
     * リクエストに、次の 1 回だけ返す応答を追加する（追加した順に使い、使い終えたら {@link #respond} の応答を返す）。
     *
     * @param key    メソッドとパス（例：{@code POST /v1/refunds}）
     * @param status HTTP の状態
     * @param body   本文
     */
    public void respondOnce(String key, int status, String body) {
        queuedResponses.computeIfAbsent(key, k -> new ConcurrentLinkedQueue<>()).add(new Response(status, body));
    }

    /**
     * 受けたリクエストを返す。
     *
     * @return 受けたリクエスト（受けた順）
     */
    public List<Request> requests() {
        return requests;
    }

    /**
     * このサーバーを宛先にした Stripe の API を作る。
     *
     * @return このサーバーを API の宛先にした Stripe の API
     */
    public StripeClient client() {
        return client("http://localhost:" + server.getAddress().getPort());
    }

    @Override
    public void close() {
        server.stop(0);
    }

    /**
     * 宛先を指定した Stripe の API（やり直しはしない）。
     *
     * @param apiBase API の宛先
     * @return Stripe の API
     */
    public static StripeClient client(String apiBase) {
        return client(apiBase, 0);
    }

    /**
     * 宛先と自動の再試行の回数を指定した Stripe の API。
     *
     * @param apiBase           API の宛先
     * @param maxNetworkRetries 自動の再試行の最大の回数
     * @return Stripe の API
     */
    static StripeClient client(String apiBase, int maxNetworkRetries) {
        return StripeClient.builder().setApiKey("sk_test_unit").setApiBase(apiBase)
                .setMaxNetworkRetries(maxNetworkRetries).build();
    }

    /**
     * このサーバーを宛先にし、自動の再試行を指定の回数にした Stripe の API を作る。
     *
     * @param maxNetworkRetries 自動の再試行の最大の回数
     * @return Stripe の API
     */
    public StripeClient clientWithRetries(int maxNetworkRetries) {
        return client("http://localhost:" + server.getAddress().getPort(), maxNetworkRetries);
    }

    /**
     * 使われていないポートを探す。
     *
     * @return 使われていないポート（つないでも誰も受けない）
     * @throws IOException ポートを探せない
     */
    public static int closedPort() throws IOException {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    /**
     * PaymentIntent の応答。
     *
     * @param id     PaymentIntent の ID
     * @param status 状態
     * @return 本文
     */
    public static String intent(String id, String status) {
        return """
                {"id": "%s", "object": "payment_intent", "amount": 6940, "currency": "jpy", "status": "%s"}"""
                .formatted(id, status);
    }

    /**
     * Checkout Session の応答。
     *
     * @param id     Session の ID
     * @param url    支払画面の URL
     * @param status 状態
     * @return 本文
     */
    public static String session(String id, String url, String status) {
        return """
                {"id": "%s", "object": "checkout.session", "url": "%s", "status": "%s"}"""
                .formatted(id, url, status);
    }

    /**
     * 支払が済んだ Checkout Session の応答（{@code expand[]=payment_intent} で PaymentIntent を含めた形）。
     *
     * @param id        Session の ID
     * @param url       支払画面の URL
     * @param intentId  PaymentIntent の ID
     * @param intentStatus PaymentIntent の状態
     * @param createdAt PaymentIntent の作成時刻（エポック秒）
     * @return 本文
     */
    public static String completedSession(String id, String url, String intentId, String intentStatus, long createdAt) {
        return """
                {"id": "%s", "object": "checkout.session", "url": "%s", "status": "complete",
                 "payment_intent": {"id": "%s", "object": "payment_intent", "amount": 6940, "currency": "jpy",
                  "status": "%s", "created": %d}}"""
                .formatted(id, url, intentId, intentStatus, createdAt);
    }

    /**
     * エラーの応答。
     *
     * @param type 種類
     * @param code コード。なければ null
     * @return 本文
     */
    public static String error(String type, String code) {
        return code == null
                ? """
                {"error": {"type": "%s", "message": "error"}}""".formatted(type)
                : """
                {"error": {"type": "%s", "code": "%s", "message": "error"}}""".formatted(type, code);
    }

    /**
     * 返す応答
     *
     * @param status HTTP の状態
     * @param body   本文
     */
    private record Response(int status, String body) {
    }

    /**
     * 受けたリクエスト
     *
     * @param key            メソッドとパス
     * @param body           本文（URL のデコードの後）
     * @param idempotencyKey 冪等キーのヘッダー
     * @param query          クエリ（URL のデコードの後。なければ空）
     */
    public record Request(String key, String body, String idempotencyKey, String query) {
    }
}
