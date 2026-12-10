package com.ecsite.config.security;

import com.ecsite.module.inventory.domain.stock.port.StockItemRepository;
import com.ecsite.support.MutableClock;
import com.ecsite.support.config.IntegrationTest;
import com.ecsite.support.data.CatalogTestData;
import com.ecsite.support.data.InventoryTestData;
import com.ecsite.support.data.ShippingTaxCategory;
import com.ecsite.support.http.TestJson;
import com.ecsite.support.security.TestSecurityConfig;
import com.ecsite.support.security.TestTokens;
import org.jooq.DSLContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;

import static com.ecsite.support.http.ProblemAssertions.problem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 認証と認可の統合テスト
 *
 * <p>token は {@link TestTokens} がテストの鍵で署名したもので、本番と同じ検証（署名・issuer・audience・有効期限・subject）と、
 * {@code admin.yaml} の {@code x-required-permission} による判定を通す。
 *
 * <p>管理 API のリクエストには既定で管理者の token が付く（{@link TestSecurityConfig}）ので、token なしは {@link TestTokens#none()} で表す。
 */
@IntegrationTest
@Transactional
class AuthorizationTest {

    // ============================== 定数 ==============================

    /**
     * 税区分の管理 API のパス
     */
    private static final String TAX_CATEGORIES = "/api/admin/tax-categories";

    /**
     * 会員のカートの店舗 API のパス（会員の token が必要な操作）
     */
    private static final String MEMBER_CART = "/api/store/me/cart";

    /**
     * 「ログインが必要」のメッセージ（messages.properties）
     */
    private static final String UNAUTHENTICATED = "ログインしてください。";

    /**
     * 「権限がない」のメッセージ（messages.properties）
     */
    private static final String FORBIDDEN = "この操作を行う権限がありません。";

    // ============================== Bean ==============================

    /**
     * API を呼ぶ MockMvc
     */
    @Autowired
    MockMvc mockMvc;

    /**
     * テストの時計（商品と在庫を作る補助が使う）
     */
    @Autowired
    MutableClock clock;

    /**
     * 在庫のリポジトリ（在庫数を調整する）
     */
    @Autowired
    StockItemRepository stockItemRepository;

    /**
     * jOOQ（送料の税区分を作る）
     */
    @Autowired
    DSLContext dsl;

    // ============================== テストの入力 ==============================

    /**
     * 空白の subject（空の文字列、空白だけ）の場合
     *
     * @return 場合の名前と subject
     */
    static Stream<Arguments> blankSubjects() {
        return Stream.of(
                Arguments.of("空の文字列", ""),
                Arguments.of("空白だけ", " "));
    }

    /**
     * UUID の文字列の解析が受け付けても、小文字の正規形式でない subject の場合
     *
     * @return 場合の名前と subject
     */
    static Stream<Arguments> nonCanonicalUuidSubjects() {
        return Stream.of(
                Arguments.of("桁の足りない形", "1-1-1-1-1"),
                Arguments.of("大文字を含む UUID", "0000000A-0000-0000-0000-000000000001"));
    }

    // ============================== テスト ==============================

    @Nested
    @DisplayName("管理 API の認証")
    class Authentication {

        @Test
        @DisplayName("AC-137 token がないと 401")
        void rejectsMissingToken() throws Exception {
            // 操作と確認：token なしで呼ぶと、「ログインが必要」
            mockMvc.perform(get(TAX_CATEGORIES).with(TestTokens.none()))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-137 有効期限の切れた token は 401")
        void rejectsExpiredToken() throws Exception {
            // 準備：2 分前に期限の切れた管理者の token
            var token = TestTokens.administrator().expiresAt(Instant.now().minusSeconds(120));

            // 操作と確認：「ログインが必要」
            mockMvc.perform(get(TAX_CATEGORIES).with(token.bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-137 署名の不正な token は 401")
        void rejectsTokenWithInvalidSignature() throws Exception {
            // 準備：知らない鍵で署名した管理者の token
            var token = TestTokens.administrator().signedByUnknownKey();

            // 操作と確認：「ログインが必要」
            mockMvc.perform(get(TAX_CATEGORIES).with(token.bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-137 token の形でない値は 401")
        void rejectsMalformedToken() throws Exception {
            // 操作と確認：token の形でない値で呼ぶと、「ログインが必要」
            mockMvc.perform(get(TAX_CATEGORIES).header("Authorization", "Bearer not-a-token"))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-138 会員の token（消費者の realm）は 401")
        void rejectsMemberToken() throws Exception {
            // 操作と確認：会員の token で呼ぶと、「ログインが必要」
            mockMvc.perform(get(TAX_CATEGORIES).with(TestTokens.member().bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-138 運営者の realm の鍵で署名していても、issuer が違えば 401")
        void rejectsTokenFromOtherIssuer() throws Exception {
            // 準備：issuer を店舗の realm にした管理者の token
            var token = TestTokens.administrator().issuer(TestTokens.STORE_ISSUER);

            // 操作と確認：「ログインが必要」
            mockMvc.perform(get(TAX_CATEGORIES).with(token.bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-138 audience が管理 API でない token は 401")
        void rejectsTokenForOtherAudience() throws Exception {
            // 準備：audience を管理画面にした管理者の token
            var token = TestTokens.administrator().audience("ec-admin-web");

            // 操作と確認：「ログインが必要」
            mockMvc.perform(get(TAX_CATEGORIES).with(token.bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-138 audience のない運営者の token は 401")
        void rejectsTokenWithoutAudience() throws Exception {
            // 準備：audience を載せない管理者の token
            var token = TestTokens.administrator().audience(null);

            // 操作と確認：「ログインが必要」
            mockMvc.perform(get(TAX_CATEGORIES).with(token.bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-649-2 税区分の一覧は、全ての権限を持つ運営者でも、subject のない token で 401")
        void rejectsAdministratorTokenWithoutSubject() throws Exception {
            // 操作と確認：subject のない管理者の token で税区分の一覧を呼ぶと、「ログインが必要」で、Bearer の token を求める
            mockMvc.perform(get(TAX_CATEGORIES).with(TestTokens.administrator().withoutSubject().bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-649-2 ログインしていればよい自分の権限の一覧も、subject のない運営者の token で 401")
        void rejectsOwnPermissionsWithoutSubject() throws Exception {
            // 操作と確認：subject のない管理者の token で自分の権限の一覧を呼ぶと、「ログインが必要」で、Bearer の token を求める
            mockMvc.perform(get("/api/admin/me").with(TestTokens.administrator().withoutSubject().bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @ParameterizedTest(name = "「{0}」")
        @MethodSource("com.ecsite.config.security.AuthorizationTest#blankSubjects")
        @DisplayName("AC-649-2 税区分の一覧は、空白の subject の運営者の token で 401")
        void rejectsAdministratorTokenWithBlankSubject(String caseName, String subject) throws Exception {
            // 操作と確認：空白の subject の管理者の token で税区分の一覧を呼ぶと、「ログインが必要」で、Bearer の token を求める
            mockMvc.perform(get(TAX_CATEGORIES).with(TestTokens.administrator().subject(subject).bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-649-2 運営者の ID を記録する在庫の調整も、全ての権限を持つ運営者の subject のない token で 401 になり、在庫数と調整の履歴は変わらない")
        void rejectsStockAdjustmentWithoutSubject() throws Exception {
            // 準備：在庫が 5 のバリアント（履歴には、準備で入荷した 1 件がある）
            ShippingTaxCategory.ensure(dsl);
            var catalog = new CatalogTestData(mockMvc, clock);
            var variantId = new InventoryTestData(stockItemRepository, clock)
                    .stockedVariant(catalog, catalog.taxCategory("標準", "10"), "商品", 5);
            var adjustments = "/api/admin/inventory/variants/" + variantId + "/adjustments";
            var historyBefore = mockMvc.perform(get(adjustments)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            // 操作：subject のない管理者の token で、在庫を調整する
            var result = mockMvc.perform(post(adjustments).with(TestTokens.administrator().withoutSubject().bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"delta": 3, "reason": "ARRIVAL", "memo": null}"""));

            // 確認：「ログインが必要」で、Bearer の token を求める
            result.andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));

            // 確認：在庫数と調整の履歴は、拒否の前と変わらない
            InventoryTestData.expectQuantity(mockMvc, variantId, 5);
            var historyAfter = mockMvc.perform(get(adjustments)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(historyAfter).isEqualTo(historyBefore);
        }

        @Test
        @DisplayName("AC-667-1 税区分の一覧は、UUID の形式でない subject の運営者の token で 401")
        void rejectsTaxCategoriesWithNonUuidSubject() throws Exception {
            // 操作と確認：UUID の形式でない subject の管理者の token で呼ぶと、「ログインが必要」で、Bearer の token を求める
            expectUnauthenticatedWithBearer(mockMvc.perform(
                    get(TAX_CATEGORIES).with(TestTokens.administrator().subject("operator-1").bearer())));
        }

        @Test
        @DisplayName("AC-667-1 自分の権限の一覧も、UUID の形式でない subject の運営者の token で 401")
        void rejectsOwnPermissionsWithNonUuidSubject() throws Exception {
            // 操作と確認：UUID の形式でない subject の管理者の token で呼ぶと、「ログインが必要」で、Bearer の token を求める
            expectUnauthenticatedWithBearer(mockMvc.perform(
                    get("/api/admin/me").with(TestTokens.administrator().subject("operator-1").bearer())));
        }

        @Test
        @DisplayName("AC-667-1 在庫の調整も、UUID の形式でない subject の運営者の token で 401 になり、在庫数と調整の履歴は変わらない")
        void rejectsStockAdjustmentWithNonUuidSubject() throws Exception {
            // 準備：在庫が 5 のバリアント
            ShippingTaxCategory.ensure(dsl);
            var catalog = new CatalogTestData(mockMvc, clock);
            var variantId = new InventoryTestData(stockItemRepository, clock)
                    .stockedVariant(catalog, catalog.taxCategory("標準", "10"), "商品", 5);
            var adjustments = "/api/admin/inventory/variants/" + variantId + "/adjustments";
            var historyBefore = mockMvc.perform(get(adjustments)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            // 操作と確認：UUID の形式でない subject の管理者の token で在庫を調整すると、「ログインが必要」
            expectUnauthenticatedWithBearer(mockMvc.perform(
                    post(adjustments).with(TestTokens.administrator().subject("operator-1").bearer())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"delta": 3, "reason": "ARRIVAL", "memo": null}""")));

            // 確認：在庫数と調整の履歴は、拒否の前と変わらない
            InventoryTestData.expectQuantity(mockMvc, variantId, 5);
            var historyAfter = mockMvc.perform(get(adjustments)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(historyAfter).isEqualTo(historyBefore);
        }

        @ParameterizedTest(name = "「{0}」")
        @MethodSource("com.ecsite.config.security.AuthorizationTest#nonCanonicalUuidSubjects")
        @DisplayName("AC-667-1 UUID の文字列の解析が受け付ける形でも、正規形式でない subject の運営者の token は 401")
        void rejectsUuidParsableNonCanonicalSubject(String caseName, String subject) throws Exception {
            // 操作と確認：税区分の一覧を呼ぶと、「ログインが必要」で、Bearer の token を求める
            expectUnauthenticatedWithBearer(mockMvc.perform(
                    get(TAX_CATEGORIES).with(TestTokens.administrator().subject(subject).bearer())));
        }

        private void expectUnauthenticatedWithBearer(ResultActions result)
                throws Exception {
            result.andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }
    }

    @Nested
    @DisplayName("店舗 API の会員向けの操作の認証")
    class StoreAuthentication {

        @Test
        @DisplayName("AC-137 店舗 API の会員向けの操作は、audience が店舗 API でない会員の token で 401")
        void rejectsMemberTokenForOtherAudience() throws Exception {
            // 準備：audience を店舗画面にした会員の token
            var token = TestTokens.member().audience("ec-store-web");

            // 操作と確認：「ログインが必要」
            mockMvc.perform(get(MEMBER_CART).with(token.bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-137 店舗 API の会員向けの操作は、有効期限の切れた token で 401")
        void rejectsExpiredMemberToken() throws Exception {
            // 準備：2 分前に期限の切れた会員の token
            var token = TestTokens.member().expiresAt(Instant.now().minusSeconds(120));

            // 操作と確認：「ログインが必要」
            mockMvc.perform(get(MEMBER_CART).with(token.bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-137 店舗 API の会員向けの操作は、署名の不正な token で 401")
        void rejectsMemberTokenWithInvalidSignature() throws Exception {
            // 準備：知らない鍵で署名した会員の token
            var token = TestTokens.member().signedByUnknownKey();

            // 操作と確認：「ログインが必要」
            mockMvc.perform(get(MEMBER_CART).with(token.bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-138 運営者の token では、店舗 API の会員向けの操作は 401")
        void rejectsOperatorToken() throws Exception {
            // 操作と確認：管理者の token で呼ぶと、「ログインが必要」
            mockMvc.perform(get(MEMBER_CART).with(TestTokens.administrator().bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-667-1 店舗 API は、UUID の形式でない subject の会員の token も受け付ける")
        void acceptsMemberTokenWithNonUuidSubject() throws Exception {
            // 準備：subject が UUID の形式でない会員の token（UUID の形式の判定は管理 API だけに適用する）
            var token = TestTokens.member().subject("member-1");

            // 操作と確認：token が不要な商品の一覧を呼ぶと、拒まれず 200
            mockMvc.perform(get("/api/store/products").with(token.bearer()))
                    .andExpect(status().isOk());
        }
    }

    @Nested
    @DisplayName("店舗 API の、subject のない会員の token")
    class StoreTokenWithoutSubject {

        @Test
        @DisplayName("AC-649-1 ログインが必要な会員のカートの取得は、subject のない会員の token で 401")
        void rejectsOperationRequiringLogin() throws Exception {
            // 操作と確認：subject のない会員の token で会員のカートを取得すると、「ログインが必要」で、Bearer の token を求める
            mockMvc.perform(get(MEMBER_CART).with(TestTokens.member().withoutSubject().bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @ParameterizedTest(name = "「{0}」")
        @MethodSource("com.ecsite.config.security.AuthorizationTest#blankSubjects")
        @DisplayName("AC-649-1 ログインが必要な会員のカートの取得は、空白の subject の会員の token で 401")
        void rejectsOperationRequiringLoginWithBlankSubject(String caseName, String subject) throws Exception {
            // 操作と確認：subject が空の文字列または空白だけの会員の token で会員のカートを取得すると、「ログインが必要」で、Bearer の token を求める
            mockMvc.perform(get(MEMBER_CART).with(TestTokens.member().subject(subject).bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }

        @Test
        @DisplayName("AC-649-1 ログインが任意のカートに入れる操作は、subject のない会員の token で 401 になり、カートは空のまま")
        void rejectsOperationWithOptionalLogin() throws Exception {
            // 準備：ログインせずに作ったカートと、拒否されなければ入れられる在庫のあるバリアント。カートの中身の表示には送料の税区分が必要
            ShippingTaxCategory.ensure(dsl);
            var cartId = TestJson.createdId(mockMvc.perform(post("/api/store/carts").with(TestTokens.none()))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
            var catalog = new CatalogTestData(mockMvc, clock);
            var variantId = new InventoryTestData(stockItemRepository, clock)
                    .stockedVariant(catalog, catalog.taxCategory("標準", "10"), "商品", 5);

            // 操作：subject のない会員の token で、カートに入れる
            var result = mockMvc.perform(post("/api/store/carts/" + cartId + "/items")
                    .with(TestTokens.member().withoutSubject().bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"variantId": "%s", "quantity": 1}""".formatted(variantId)));

            // 確認：「ログインが必要」で、Bearer の token を求める
            result.andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));

            // 確認：カートは空のまま
            mockMvc.perform(get("/api/store/carts/" + cartId).with(TestTokens.none()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items").isEmpty());
        }

        @Test
        @DisplayName("AC-649-1 token が不要な商品の一覧も、subject のない会員の token で 401")
        void rejectsOperationWithoutLogin() throws Exception {
            // 操作と確認：subject のない会員の token で商品の一覧を呼ぶと、「ログインが必要」で、Bearer の token を求める
            mockMvc.perform(get("/api/store/products").with(TestTokens.member().withoutSubject().bearer()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }
    }

    @Nested
    @DisplayName("token が不要な店舗 API の操作の、無効な token")
    class PublicStoreOperationWithInvalidToken {

        /**
         * 無効な token を付ける処理を返す。
         *
         * @return テストの入力（ケース名と、token を付ける処理）
         */
        static Stream<Arguments> invalidTokens() {
            return Stream.of(
                    Arguments.of("署名の誤り", TestTokens.member().signedByUnknownKey().bearer()),
                    Arguments.of("有効期限切れ", TestTokens.member().expiresAt(Instant.now().minusSeconds(120)).bearer()),
                    Arguments.of("audience の違い", TestTokens.member().audience("ec-store-web").bearer()),
                    Arguments.of("運営者の realm の token", TestTokens.administrator().bearer()),
                    Arguments.of("token の形でない値", (RequestPostProcessor) request -> {
                        // 既定の会員の token を置き換える
                        request.removeHeader(HttpHeaders.AUTHORIZATION);
                        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer not-a-token");
                        return request;
                    }));
        }

        @ParameterizedTest(name = "「{0}」")
        @MethodSource("invalidTokens")
        @DisplayName("DC-477-9 token が不要な店舗 API の操作も、無効な token を付けると 401")
        void rejectsInvalidToken(String name, RequestPostProcessor token) throws Exception {
            // 操作と確認：無効な token を付けて商品の一覧を呼ぶと、「ログインが必要」
            mockMvc.perform(get("/api/store/products").with(token))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }
    }

    @Nested
    @DisplayName("管理 API の権限")
    class Permission {

        @Test
        @DisplayName("AC-136 操作の権限があれば使える")
        void allowsWithPermission() throws Exception {
            // 操作と確認：税区分の参照の権限で一覧を呼ぶと、使える
            mockMvc.perform(get(TAX_CATEGORIES).with(TestTokens.operator("tax:read").bearer()))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("AC-136 パスに変数のある操作も、権限があれば使える")
        void allowsPathWithVariable() throws Exception {
            // 操作と確認：税区分の参照の権限で、ない税区分を呼ぶと、認可を通って見つからない（404）
            mockMvc.perform(get(TAX_CATEGORIES + "/" + UUID.randomUUID()).with(TestTokens.operator("tax:read").bearer()))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("AC-136 ほかの資源の権限だけでは 403")
        void forbidsWithPermissionOfOtherResource() throws Exception {
            // 操作と確認：商品の権限だけで税区分を呼ぶと、「権限がない」
            mockMvc.perform(get(TAX_CATEGORIES).with(TestTokens.operator("product:read", "product:write").bearer()))
                    .andExpect(status().isForbidden())
                    .andExpectAll(problem("FORBIDDEN", FORBIDDEN));
        }

        @Test
        @DisplayName("AC-136 参照の権限だけでは、更新は 403")
        void forbidsWriteWithReadPermission() throws Exception {
            // 操作と確認：税区分の参照の権限で登録すると、「権限がない」
            mockMvc.perform(post(TAX_CATEGORIES).with(TestTokens.operator("tax:read").bearer())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\": \"標準\"}"))
                    .andExpect(status().isForbidden())
                    .andExpectAll(problem("FORBIDDEN", FORBIDDEN));
        }

        @Test
        @DisplayName("AC-136 権限のない運営者の token は 403")
        void forbidsWithoutPermission() throws Exception {
            // 操作と確認：権限のない運営者の token で呼ぶと、「権限がない」
            mockMvc.perform(get(TAX_CATEGORIES).with(TestTokens.operator().bearer()))
                    .andExpect(status().isForbidden())
                    .andExpectAll(problem("FORBIDDEN", FORBIDDEN));
        }
    }

    @Nested
    @DisplayName("admin.yaml にないリクエストの拒否")
    class DefaultDeny {

        @Test
        @DisplayName("NFR-3 admin.yaml にないメソッドは、すべての権限があっても 403")
        void forbidsUndeclaredMethod() throws Exception {
            // 操作と確認：管理者の token で、税区分の一覧を DELETE すると、「権限がない」
            mockMvc.perform(delete(TAX_CATEGORIES).with(TestTokens.administrator().bearer()))
                    .andExpect(status().isForbidden())
                    .andExpectAll(problem("FORBIDDEN", FORBIDDEN));
        }

        @Test
        @DisplayName("NFR-3 admin.yaml にないパスは、すべての権限があっても 403")
        void forbidsUndeclaredPath() throws Exception {
            // 操作と確認：管理者の token で、契約にないパスを呼ぶと、「権限がない」
            mockMvc.perform(get("/api/admin/undeclared").with(TestTokens.administrator().bearer()))
                    .andExpect(status().isForbidden())
                    .andExpectAll(problem("FORBIDDEN", FORBIDDEN));
        }

        @Test
        @DisplayName("NFR-3 admin.yaml にない PATCH は、すべての権限があっても 403")
        void forbidsUndeclaredPatch() throws Exception {
            // 操作と確認：管理者の token で、税区分を PATCH すると、「権限がない」
            mockMvc.perform(patch(TAX_CATEGORIES + "/" + UUID.randomUUID()).with(TestTokens.administrator().bearer()))
                    .andExpect(status().isForbidden())
                    .andExpectAll(problem("FORBIDDEN", FORBIDDEN));
        }

        @Test
        @DisplayName("NFR-3 admin.yaml にないリクエストも、token がなければ 401")
        void rejectsUndeclaredWithoutToken() throws Exception {
            // 操作と確認：token なしで、契約にないパスを呼ぶと、「ログインが必要」
            mockMvc.perform(get("/api/admin/undeclared").with(TestTokens.none()))
                    .andExpect(status().isUnauthorized())
                    .andExpectAll(problem("UNAUTHENTICATED", UNAUTHENTICATED));
        }
    }

    @Nested
    @DisplayName("認証のない店舗 API と運用の口")
    class Public {

        @Test
        @DisplayName("店舗 API の商品の一覧は、token なしで使える")
        void storeProductsWithoutToken() throws Exception {
            // 操作と確認：token なしで使える
            mockMvc.perform(get("/api/store/products").with(TestTokens.none()))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("店舗 API のカートの作成は、token なしで使える")
        void storeCartWithoutToken() throws Exception {
            // 操作と確認：token なしで作れる
            mockMvc.perform(post("/api/store/carts").with(TestTokens.none()))
                    .andExpect(status().isCreated());
        }

        @Test
        @DisplayName("ヘルスチェックは token なしで使える")
        void healthWithoutToken() throws Exception {
            // 操作と確認：token なしで使える
            mockMvc.perform(get("/actuator/health"))
                    .andExpect(status().isOk());
        }
    }
}
