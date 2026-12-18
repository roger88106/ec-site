package com.ecsite.support.http;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;

import java.util.List;
import java.util.Map;

/**
 * 統合テストのメールの受け手
 *
 * <p>起動済みの Mailpit コンテナが SMTP で受けたメールを、Mailpit の API で読む。コンテナの起動と停止はしない。
 *
 * <p>受けたメールは全てのテストで共有する。テストは宛先を毎回変えて、他のテストのメールと混ぜない。
 */
public class Mailpit {

    /**
     * SMTP のポート
     */
    public static final int SMTP_PORT = 1025;

    /**
     * API と画面のポート
     */
    public static final int HTTP_PORT = 8025;

    /**
     * コンテナ
     */
    private final GenericContainer<?> container;

    /**
     * Mailpit の API
     */
    private final RestClient api;

    /**
     * 起動済みのコンテナを受け取り、API の接続先をそのコンテナに向ける。
     *
     * @param container 起動済みの Mailpit コンテナ（{@link #SMTP_PORT} と {@link #HTTP_PORT} を公開したもの）
     */
    public Mailpit(GenericContainer<?> container) {
        this.container = container;
        api = RestClient.builder()
                .requestFactory(new JdkClientHttpRequestFactory())
                .baseUrl("http://" + container.getHost() + ":" + container.getMappedPort(HTTP_PORT) + "/api/v1")
                .build();
    }

    /**
     * SMTP のホストを返す。
     *
     * @return テストの JVM から見た SMTP のホスト
     */
    public String smtpHost() {
        return container.getHost();
    }

    /**
     * SMTP のポートを返す。
     *
     * @return テストの JVM から見た SMTP のポート（割り当てられたポート）
     */
    public int smtpPort() {
        return container.getMappedPort(SMTP_PORT);
    }

    /**
     * 宛先に届いたメールを、届いた順に返す。
     *
     * @param address 宛先のメールアドレス
     * @return 届いたメール
     */
    // Mailpit の JSON を読んだ汎用の Map を、API の応答の形が決まっているので、型を当てはめて読む
    @SuppressWarnings("unchecked")
    public List<Message> messagesTo(String address) {
        Map<String, Object> result = api.get()
                .uri(uri -> uri.path("/search").queryParam("query", "to:\"" + address + "\"").build())
                .retrieve()
                .body(Map.class);
        var messages = (List<Map<String, Object>>) result.get("messages");
        return messages.reversed().stream()
                .map(summary -> {
                    Map<String, Object> message = api.get().uri("/message/{id}", summary.get("ID")).retrieve().body(Map.class);
                    var from = (Map<String, Object>) message.get("From");
                    return new Message((String) from.get("Address"), (String) message.get("Subject"), (String) message.get("Text"));
                })
                .toList();
    }

    /**
     * 届いたメール
     *
     * @param from    送信元
     * @param subject 件名
     * @param text    本文（テキスト）
     */
    public record Message(String from, String subject, String text) {
    }
}
