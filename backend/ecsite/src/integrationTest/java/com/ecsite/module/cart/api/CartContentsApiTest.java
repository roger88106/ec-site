package com.ecsite.module.cart.api;

import com.ecsite.common.model.id.CartId;
import com.ecsite.common.model.id.MemberId;
import com.ecsite.common.model.id.VariantId;
import com.ecsite.module.cart.api.model.CartContents;
import com.ecsite.module.cart.event.CartChanged;
import com.ecsite.module.inventory.domain.stock.port.StockItemRepository;
import com.ecsite.support.MutableClock;
import com.ecsite.support.config.IntegrationTest;
import com.ecsite.support.data.CatalogTestData;
import com.ecsite.support.data.InventoryTestData;
import com.ecsite.support.data.OrderTestData;
import com.ecsite.support.security.TestTokens;
import org.jooq.DSLContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static com.ecsite.jooq.cart.Tables.CART_;
import static com.ecsite.jooq.cart.Tables.CART_ITEM;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * カートの内容の API の統合テスト
 *
 * <p>注文の確定でカートから品目を除く操作の、トランザクションの前提を確認する。
 * トランザクションの外から呼ぶので、データはコミットする。テストごとの会員のカートを使う。
 */
@IntegrationTest
@RecordApplicationEvents
class CartContentsApiTest {

    // ============================== 定数 ==============================

    /**
     * カートの有効期間（最後の変更から 30 日）
     *
     * <p>本番の定数 {@code Cart.LIFETIME} は非公開で見えないので、ここに置く。
     */
    private static final Duration CART_LIFETIME = Duration.ofDays(30);

    /**
     * 有効期間を 1 時間過ぎるまで進める時間
     */
    private static final Duration PAST_EXPIRY = CART_LIFETIME.plusHours(1);

    // ============================== Bean ==============================

    @Autowired
    CartContentsApi api;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    MutableClock clock;

    @Autowired
    StockItemRepository stockItemRepository;

    @Autowired
    DSLContext dsl;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    ApplicationEvents events;

    // ============================== テスト ==============================

    @Nested
    @DisplayName("会員のカートの ID の照会")
    class FindMemberCartId {

        @Test
        @DisplayName("会員のカートがあれば、その ID を返す")
        void returnsIdOfExistingCart() throws Exception {
            // 準備：会員のカートを作る
            var cartId = new CartId(new OrderTestData(mockMvc).cart(TestTokens.member().subject(UUID.randomUUID()).bearer()));
            var memberId = api.find(cartId).orElseThrow().memberId();

            // 操作と確認：カートの ID を返す
            assertThat(api.findMemberCartId(memberId)).contains(cartId);
        }

        @Test
        @DisplayName("会員のカートがなければ空を返し、呼んだ後もカートは作られない")
        void returnsEmptyWithoutCreatingCart() {
            // 準備：カートを持たない会員
            var memberId = new MemberId(UUID.randomUUID());

            // 操作と確認：空を返す
            assertThat(api.findMemberCartId(memberId)).isEmpty();

            // 確認：カートは作られていない
            assertThat(dsl.fetchCount(CART_, CART_.MEMBER_ID.eq(memberId.value()))).isZero();
        }
    }

    @Nested
    @DisplayName("カートの内容の取得")
    class Find {

        @Test
        @DisplayName("カートがなければ空を返す")
        void returnsEmptyWithoutCart() {
            // 操作と確認：存在しないカートは空
            assertThat(api.find(new CartId(UUID.randomUUID()))).isEmpty();
        }

        @Test
        @DisplayName("期限切れのカートは、カートの ID は返し、品目は空にする")
        void returnsEmptyItemsForExpiredCart() throws Exception {
            // 準備：品目を入れたカートの、有効期間が過ぎた後
            var cart = expiredCartWithItem();

            // 操作：内容を取得する
            var contents = api.find(cart.cartId()).orElseThrow();

            // 確認：カートはあるが、品目は空
            assertThat(contents.cartId()).isEqualTo(cart.cartId());
            assertThat(contents.items()).isEmpty();
        }
    }

    @Nested
    @DisplayName("品目の削除（カートがないとき・期限切れのとき）")
    class RemoveItemsOfMissingOrExpired {

        @Test
        @DisplayName("カートがなければ、何もせず、カートも作らず、イベントも発行しない")
        void doesNothingWithoutCart() {
            // 準備：存在しないカート
            var cartId = new CartId(UUID.randomUUID());
            var eventsBefore = events.stream(CartChanged.class).count();

            // 操作：トランザクションの中で削除する（例外にならない）
            inTransaction(() -> api.removeItems(cartId, List.of(new VariantId(UUID.randomUUID())), clock.instant()));

            // 確認：カートは作られず、イベントも増えない
            assertThat(dsl.fetchCount(CART_, CART_.ID.eq(cartId.value()))).isZero();
            assertThat(events.stream(CartChanged.class).count()).isEqualTo(eventsBefore);
        }

        @Test
        @DisplayName("期限切れのカートは、何も変えず、イベントも発行しない")
        void doesNothingForExpiredCart() throws Exception {
            // 準備：品目を入れたカートの、有効期間が過ぎた後。バージョンとイベントの数を控える
            var cart = expiredCartWithItem();
            var versionBefore = dsl.select(CART_.VERSION).from(CART_).where(CART_.ID.eq(cart.cartId().value())).fetchOne(CART_.VERSION);
            var eventsBefore = events.stream(CartChanged.class).count();

            // 操作：入れた品目を削除する（例外にならない）
            inTransaction(() -> api.removeItems(cart.cartId(), List.of(cart.variantId()), clock.instant()));

            // 確認：バージョンも品目の行も変わらず、イベントも増えない
            assertThat(dsl.select(CART_.VERSION).from(CART_).where(CART_.ID.eq(cart.cartId().value())).fetchOne(CART_.VERSION))
                    .isEqualTo(versionBefore);
            assertThat(dsl.fetchCount(CART_ITEM, CART_ITEM.CART_ID.eq(cart.cartId().value()))).isEqualTo(1);
            assertThat(events.stream(CartChanged.class).count()).isEqualTo(eventsBefore);
        }
    }

    @Nested
    @DisplayName("トランザクションの前提")
    class TransactionPrecondition {

        @Test
        @DisplayName("品目の除去は、トランザクションの外から呼ぶと失敗し、品目は残る")
        void removeItemsFailsOutsideTransaction() throws Exception {
            // 準備：テストごとの会員のカートに、在庫のあるバリアントを 1 個入れる
            var catalog = new CatalogTestData(mockMvc, clock);
            var variantId = new InventoryTestData(stockItemRepository, clock)
                    .stockedVariant(catalog, catalog.taxCategory("標準 " + UUID.randomUUID(), "10"), "商品", 5);
            var member = TestTokens.member().subject(UUID.randomUUID()).bearer();
            var orders = new OrderTestData(mockMvc);
            var cartId = orders.cart(member);
            orders.add(cartId, variantId, 1, member);

            // 操作と確認：トランザクションの外で除くと失敗する
            assertThatThrownBy(() -> api.removeItems(new CartId(cartId), List.of(new VariantId(variantId)), clock.instant()))
                    .isInstanceOf(IllegalTransactionStateException.class);

            // 確認：品目は除かれずに残る
            assertThat(api.find(new CartId(cartId)).orElseThrow().items())
                    .extracting(CartContents.Item::variantId)
                    .containsExactly(new VariantId(variantId));
        }
    }

    // ============================== 準備の補助 ==============================

    /**
     * 期限切れのカート
     *
     * @param cartId    カート ID
     * @param variantId 入れた品目のバリアント ID
     */
    private record ExpiredCart(CartId cartId, VariantId variantId) {
    }

    /**
     * 会員のカートに在庫のあるバリアントを 1 個入れ、時計を有効期間の後に進める。
     *
     * @return 期限切れのカート
     */
    private ExpiredCart expiredCartWithItem() throws Exception {
        var catalog = new CatalogTestData(mockMvc, clock);
        var variantId = new InventoryTestData(stockItemRepository, clock)
                .stockedVariant(catalog, catalog.taxCategory("標準 " + UUID.randomUUID(), "10"), "商品", 5);
        var member = TestTokens.member().subject(UUID.randomUUID()).bearer();
        var orders = new OrderTestData(mockMvc);
        var cartId = orders.cart(member);
        orders.add(cartId, variantId, 1, member);
        clock.advance(PAST_EXPIRY);
        return new ExpiredCart(new CartId(cartId), new VariantId(variantId));
    }

    /**
     * トランザクションの中で実行する。
     *
     * @param action 実行する処理
     */
    private void inTransaction(Runnable action) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> action.run());
    }
}
