package com.ecsite.module.order.support;

import com.jayway.jsonpath.JsonPath;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 管理の注文の一覧を、条件に合う全てのページから集めて確認するテストの補助
 *
 * <p>他のテストの注文が一覧に混ざっても、自分の注文を ID で識別して確認できる。
 */
public final class AdminOrderLists {

    /**
     * API のパス
     */
    private static final String BASE = "/api/admin/orders";

    /**
     * API を呼ぶ MockMvc
     */
    private final MockMvc mockMvc;

    /**
     * 補助を作る。
     *
     * @param mockMvc API を呼ぶ MockMvc
     */
    public AdminOrderLists(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    /**
     * 条件に合う注文を、全てのページから集めて、一覧の順に返す。
     *
     * <p>1 ページ 100 件で、最後のページまで取得する。各ページの応答が 200 であることも確認する。
     *
     * @param params 条件の名前と値を交互に並べたもの
     * @return 条件に合う注文の行（一覧の順）
     * @throws Exception 一覧の取得に失敗したとき
     */
    public List<Map<String, Object>> listAll(String... params) throws Exception {
        var items = new ArrayList<Map<String, Object>>();
        int totalPages = 1;
        for (int page = 1; page <= totalPages; page++) {
            var request = get(BASE).param("page", String.valueOf(page)).param("size", "100");
            for (int i = 0; i < params.length; i += 2) {
                request.param(params[i], params[i + 1]);
            }
            var body = mockMvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            totalPages = JsonPath.read(body, "$.totalPages");
            List<Map<String, Object>> pageItems = JsonPath.read(body, "$.items");
            items.addAll(pageItems);
        }
        return items;
    }

    /**
     * 行のうち、指定した注文のものの ID を、行の順に返す。
     *
     * <p>他のテストの注文を除き、自分の注文の並びだけを確認するのに使う。
     *
     * @param items    一覧の行
     * @param orderIds 探す注文の ID
     * @return 見つかった注文の ID（行の順）
     */
    public static List<String> idsOf(List<Map<String, Object>> items, UUID... orderIds) {
        var wanted = Arrays.stream(orderIds).map(UUID::toString).collect(Collectors.toSet());
        return items.stream().map(item -> (String) item.get("id")).filter(wanted::contains).toList();
    }

    /**
     * 指定した注文の行を返す。
     *
     * @param items   一覧の行
     * @param orderId 注文 ID
     * @return 注文の行
     * @throws java.util.NoSuchElementException 行に注文がないとき
     */
    public static Map<String, Object> itemOf(List<Map<String, Object>> items, UUID orderId) {
        return items.stream().filter(item -> orderId.toString().equals(item.get("id"))).findFirst().orElseThrow();
    }
}
