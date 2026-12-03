package com.ecsite.module.inventory.domain.stock;

import com.ecsite.common.model.id.OperatorId;
import com.ecsite.common.model.id.OrderId;
import com.ecsite.common.model.value.Operator;
import com.ecsite.module.inventory.domain.InventoryErrorCode;
import com.ecsite.module.inventory.domain.stock.vo.StockAdjustmentId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.UUID;

import static com.ecsite.support.BusinessErrorAssertions.assertBusinessError;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 在庫調整の単体テスト
 *
 * <p>運営者の調整（{@link StockAdjustment#create}）と注文による調整（{@link StockAdjustment#forOrder}）の作り方だけを確認する。
 * 在庫数への反映と、負になる・上限を超える調整の拒否は、Repository と API の統合テストが確認する。
 */
class StockAdjustmentTest {

    // ============================== 定数 ==============================

    /**
     * テストの現在時刻
     *
     * <p>日本時間の 2026-10-08 00:00。
     */
    private static final Instant NOW = Instant.parse("2026-10-07T15:00:00Z");

    /**
     * 調整した運営者
     */
    private static final Operator OPERATOR = new Operator(new OperatorId(UUID.randomUUID()), "管理 花子");

    /**
     * 作る調整の ID
     */
    private static final StockAdjustmentId ADJUSTMENT_ID = new StockAdjustmentId(UUID.fromString("00000000-0000-0000-0000-0000000000e1"));

    /**
     * 入荷の増減量
     */
    private static final int ARRIVAL_DELTA = 10;

    /**
     * 入荷のメモ
     */
    private static final String ARRIVAL_MEMO = "入荷分";

    /**
     * 理由「その他」のメモ
     */
    private static final String OTHER_MEMO = "サンプル出荷";

    /**
     * メモの最大の文字数
     */
    private static final int MEMO_MAX_LENGTH = StockAdjustment.MEMO_MAX_LENGTH;

    /**
     * 注文による減算の増減量
     */
    private static final int ORDER_DELTA = -2;

    /**
     * 注文番号
     */
    private static final String ORDER_NUMBER = "20261010-482915";

    // ============================== テスト ==============================

    @Nested
    @DisplayName("増減量")
    class Delta {

        @Test
        @DisplayName("AC-42 増減量と理由で、運営者の調整を作れる")
        void creates() {
            // 操作：入荷の調整を作る
            var adjustment = StockAdjustment.create(ADJUSTMENT_ID, ARRIVAL_DELTA, StockAdjustmentReason.ARRIVAL, ARRIVAL_MEMO, OPERATOR, NOW);

            // 確認：渡した値を持つ
            assertArrivalAdjustment(adjustment);
        }

        @Test
        @DisplayName("AC-42 減らす調整も作れる")
        void createsNegativeDelta() {
            // 操作：破損・紛失で 3 減らす調整を作る
            var adjustment = StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), -3, StockAdjustmentReason.DAMAGE_OR_LOSS, null, OPERATOR, NOW);

            // 確認：増減量が負のまま
            assertThat(adjustment.delta()).isEqualTo(-3);
        }

        @Test
        @DisplayName("増減量が 0 なら拒否される")
        void rejectsZeroDelta() {
            // 操作と確認：業務のエラー INVALID_STOCK_DELTA で拒否される
            assertBusinessError(() -> StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), 0, StockAdjustmentReason.ARRIVAL, null, OPERATOR, NOW),
                    InventoryErrorCode.INVALID_STOCK_DELTA);
        }

        @Test
        @DisplayName("AC-42 運営者の 1 回の増やす量は、上限ちょうどの 1,000,000 まで作れる")
        void acceptsDeltaAtMax() {
            // 操作：上限ちょうどの調整を作る
            var adjustment = StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), StockAdjustment.MAX_MANUAL_DELTA, StockAdjustmentReason.ARRIVAL, null, OPERATOR, NOW);

            // 確認：増減量がそのまま
            assertThat(adjustment.delta()).isEqualTo(StockAdjustment.MAX_MANUAL_DELTA);
        }

        @Test
        @DisplayName("AC-42 運営者の 1 回の減らす量は、下限ちょうどの -1,000,000 まで作れる")
        void acceptsDeltaAtMin() {
            // 操作：下限ちょうどの調整を作る
            var adjustment = StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), -StockAdjustment.MAX_MANUAL_DELTA, StockAdjustmentReason.ARRIVAL, null, OPERATOR, NOW);

            // 確認：増減量がそのまま
            assertThat(adjustment.delta()).isEqualTo(-StockAdjustment.MAX_MANUAL_DELTA);
        }

        @ParameterizedTest(name = "「{0}」")
        @ValueSource(ints = {StockAdjustment.MAX_MANUAL_DELTA + 1, Integer.MAX_VALUE})
        @DisplayName("AC-42 運営者の 1 回の増やす量が上限の 1,000,000 を超えれば拒否される")
        void rejectsDeltaOverMax(int delta) {
            // 操作と確認：業務のエラー INVALID_STOCK_DELTA で拒否される
            assertBusinessError(() -> StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), delta, StockAdjustmentReason.ARRIVAL, null, OPERATOR, NOW),
                    InventoryErrorCode.INVALID_STOCK_DELTA);
        }

        @ParameterizedTest(name = "「{0}」")
        @ValueSource(ints = {-StockAdjustment.MAX_MANUAL_DELTA - 1, Integer.MIN_VALUE})
        @DisplayName("AC-42 運営者の 1 回の減らす量が下限の -1,000,000 を下回れば拒否される")
        void rejectsDeltaUnderMin(int delta) {
            // 操作と確認：業務のエラー INVALID_STOCK_DELTA で拒否される
            assertBusinessError(() -> StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), delta, StockAdjustmentReason.ARRIVAL, null, OPERATOR, NOW),
                    InventoryErrorCode.INVALID_STOCK_DELTA);
        }
    }

    @Nested
    @DisplayName("理由とメモ")
    class ReasonAndMemo {

        @ParameterizedTest(name = "「{0}」")
        @EnumSource(value = StockAdjustmentReason.class, names = {"OTHER", "ORDER", "ORDER_CANCELLATION"},
                mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("AC-46 その他以外の理由では、メモは省略できる")
        void acceptsMissingMemoForReasonsOtherThanOther(StockAdjustmentReason reason) {
            // 操作と確認：メモなしで作れる
            assertThatCode(() -> StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), 1, reason, null, OPERATOR, NOW)).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "「{0}」")
        @NullAndEmptySource
        @ValueSource(strings = " ")
        @DisplayName("AC-46 理由がその他なら、メモは必須")
        void requiresMemoForOther(String memo) {
            // 操作と確認：業務のエラー STOCK_MEMO_REQUIRED で拒否される
            assertBusinessError(() -> StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), 1, StockAdjustmentReason.OTHER, memo, OPERATOR, NOW),
                    InventoryErrorCode.STOCK_MEMO_REQUIRED);
        }

        @Test
        @DisplayName("AC-46 理由がその他で、メモがあれば作れる")
        void acceptsOtherWithMemo() {
            // 操作：メモ付きで、理由「その他」の調整を作る
            var adjustment = StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), 1, StockAdjustmentReason.OTHER, OTHER_MEMO, OPERATOR, NOW);

            // 確認：メモを持つ
            assertThat(adjustment.memo()).isEqualTo(OTHER_MEMO);
        }

        @Test
        @DisplayName("メモは 500 文字ちょうどまで作れる")
        void acceptsMemoUpTo500Characters() {
            // 操作と確認：上限ちょうどの長さのメモで作れる
            assertThatCode(() -> StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), 1, StockAdjustmentReason.OTHER, "あ".repeat(MEMO_MAX_LENGTH), OPERATOR, NOW))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("メモが 500 文字を超えれば、プログラムの誤りとして拒否される")
        void rejectsMemoOver500Characters() {
            // 操作と確認：上限を 1 文字超えるメモは、メモの値を含まないメッセージを持つ IllegalArgumentException で拒否される
            assertThatThrownBy(() -> StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), 1, StockAdjustmentReason.OTHER, "あ".repeat(MEMO_MAX_LENGTH + 1), OPERATOR, NOW))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("メモが 500 文字を超えている")
                    .hasMessageNotContaining("あ");
        }

        @Test
        @DisplayName("空白だけのメモは、メモなしとして扱う")
        void treatsBlankMemoAsNull() {
            // 操作：空白だけのメモで調整を作る
            var adjustment = StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), 1, StockAdjustmentReason.ARRIVAL, " ", OPERATOR, NOW);

            // 確認：メモがない
            assertThat(adjustment.memo()).isNull();
        }
    }

    @Nested
    @DisplayName("注文に由来する調整")
    class FromOrder {

        @ParameterizedTest(name = "「{0}」")
        @EnumSource(value = StockAdjustmentReason.class, names = {"ORDER", "ORDER_CANCELLATION"})
        @DisplayName("AC-107 運営者の調整では、注文に由来する理由を選べない")
        void rejectsOrderReasonsForManualAdjustment(StockAdjustmentReason reason) {
            // 操作と確認：プログラムの誤りとして、IllegalArgumentException で拒否される
            assertThatThrownBy(() -> StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), 1, reason, null, OPERATOR, NOW))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("注文に由来する理由は運営者の調整で選べない");
        }

        @Test
        @DisplayName("AC-107 注文による調整は、注文 ID と注文番号を持ち、メモを持たない")
        void createsOrderAdjustment() {
            // 準備：注文
            var orderId = new OrderId(UUID.randomUUID());

            // 操作：注文による減算の調整を作る
            var adjustment = StockAdjustment.forOrder(ADJUSTMENT_ID, ORDER_DELTA, StockAdjustmentReason.ORDER, orderId, ORDER_NUMBER, NOW);

            // 確認：注文の写しを持ち、メモを持たない
            assertOrderAdjustment(adjustment, orderId, ORDER_DELTA, StockAdjustmentReason.ORDER);
        }

        @Test
        @DisplayName("AC-107 注文のキャンセルによる戻しの調整を、理由「注文のキャンセル」で作れる")
        void createsCancellationAdjustment() {
            // 準備：注文
            var orderId = new OrderId(UUID.randomUUID());

            // 操作：注文のキャンセルで 2 個戻す調整を作る
            var adjustment = StockAdjustment.forOrder(ADJUSTMENT_ID, -ORDER_DELTA, StockAdjustmentReason.ORDER_CANCELLATION, orderId,
                    ORDER_NUMBER, NOW);

            // 確認：増える調整で、理由が注文のキャンセルで、注文の写しを持ち、メモを持たない
            assertOrderAdjustment(adjustment, orderId, -ORDER_DELTA, StockAdjustmentReason.ORDER_CANCELLATION);
        }

        @Test
        @DisplayName("注文による調整でも、増減量が 0 なら拒否される")
        void rejectsZeroDeltaForOrder() {
            // 操作と確認：業務のエラー INVALID_STOCK_DELTA で拒否される
            assertBusinessError(() -> StockAdjustment.forOrder(new StockAdjustmentId(UUID.randomUUID()), 0, StockAdjustmentReason.ORDER, new OrderId(UUID.randomUUID()), ORDER_NUMBER, NOW),
                    InventoryErrorCode.INVALID_STOCK_DELTA);
        }

        @ParameterizedTest(name = "増減量 {0}")
        @ValueSource(ints = {1, Integer.MAX_VALUE})
        @DisplayName("理由が注文で増減量が正なら、プログラムの誤りとして拒否される")
        void rejectsPositiveDeltaForOrder(int delta) {
            // 操作と確認：プログラムの誤りとして拒否される
            assertThatThrownBy(() -> StockAdjustment.forOrder(new StockAdjustmentId(UUID.randomUUID()), delta, StockAdjustmentReason.ORDER, new OrderId(UUID.randomUUID()), ORDER_NUMBER, NOW))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @ParameterizedTest(name = "増減量 {0}")
        @ValueSource(ints = {-1, Integer.MIN_VALUE})
        @DisplayName("理由が注文のキャンセルで増減量が負なら、プログラムの誤りとして拒否される")
        void rejectsNegativeDeltaForCancellation(int delta) {
            // 操作と確認：プログラムの誤りとして拒否される
            assertThatThrownBy(() -> StockAdjustment.forOrder(new StockAdjustmentId(UUID.randomUUID()), delta, StockAdjustmentReason.ORDER_CANCELLATION, new OrderId(UUID.randomUUID()),
                    ORDER_NUMBER, NOW)).isInstanceOf(IllegalArgumentException.class);
        }

        @ParameterizedTest(name = "増減量 {0}")
        @ValueSource(ints = {-1, Integer.MIN_VALUE})
        @DisplayName("理由が注文で増減量が負なら、境界の値でも作れる")
        void acceptsNegativeDeltaForOrder(int delta) {
            // 操作と確認：例外にならない
            assertThatCode(() -> StockAdjustment.forOrder(new StockAdjustmentId(UUID.randomUUID()), delta, StockAdjustmentReason.ORDER, new OrderId(UUID.randomUUID()), ORDER_NUMBER, NOW))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "増減量 {0}")
        @ValueSource(ints = {1, Integer.MAX_VALUE})
        @DisplayName("理由が注文のキャンセルで増減量が正なら、境界の値でも作れる")
        void acceptsPositiveDeltaForCancellation(int delta) {
            // 操作と確認：例外にならない
            assertThatCode(() -> StockAdjustment.forOrder(new StockAdjustmentId(UUID.randomUUID()), delta, StockAdjustmentReason.ORDER_CANCELLATION, new OrderId(UUID.randomUUID()),
                    ORDER_NUMBER, NOW)).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "「{0}」")
        @EnumSource(value = StockAdjustmentReason.class, names = {"ORDER", "ORDER_CANCELLATION"}, mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("注文による調整は、運営者の理由では作れない（プログラムの誤り）")
        void rejectsOperatorReasonsForOrder(StockAdjustmentReason reason) {
            // 操作と確認：プログラムの誤りとして拒否される
            assertThatThrownBy(() -> StockAdjustment.forOrder(new StockAdjustmentId(UUID.randomUUID()), ORDER_DELTA, reason, new OrderId(UUID.randomUUID()), ORDER_NUMBER, NOW))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("複数の条件に違反したときのエラーの順")
    class ErrorOrder {

        @Test
        @DisplayName("増減量が 0 で理由が注文に由来するとき、INVALID_STOCK_DELTA が返る")
        void deltaBeforeReasonInCreate() {
            // 操作と確認：増減量の誤りが先
            assertBusinessError(() -> StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), 0, StockAdjustmentReason.ORDER, null, OPERATOR, NOW),
                    InventoryErrorCode.INVALID_STOCK_DELTA);
        }

        @Test
        @DisplayName("増減量が上限を超え理由が注文に由来するとき、INVALID_STOCK_DELTA が返る")
        void rangeBeforeReasonInCreate() {
            // 操作と確認：増減量の誤りが先
            assertBusinessError(() -> StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), StockAdjustment.MAX_MANUAL_DELTA + 1, StockAdjustmentReason.ORDER, null, OPERATOR, NOW),
                    InventoryErrorCode.INVALID_STOCK_DELTA);
        }

        @Test
        @DisplayName("理由が注文に由来しメモが長すぎるとき、理由の検査の例外になる")
        void reasonBeforeMemoLengthInCreate() {
            // 操作と確認：理由の検査がメモの長さの検査より先に行われる（メッセージで理由の検査と分かる）
            assertThatThrownBy(() -> StockAdjustment.create(new StockAdjustmentId(UUID.randomUUID()), ARRIVAL_DELTA, StockAdjustmentReason.ORDER,
                    "あ".repeat(MEMO_MAX_LENGTH + 1), OPERATOR, NOW))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("注文に由来する理由は運営者の調整で選べない");
        }

        @Test
        @DisplayName("注文による調整で、増減量が 0 かつ運営者が選ぶ理由のとき、INVALID_STOCK_DELTA が返る")
        void deltaBeforeReasonInForOrder() {
            // 操作と確認：増減量の誤りが先
            assertBusinessError(() -> StockAdjustment.forOrder(new StockAdjustmentId(UUID.randomUUID()), 0, StockAdjustmentReason.ARRIVAL, new OrderId(UUID.randomUUID()), ORDER_NUMBER, NOW),
                    InventoryErrorCode.INVALID_STOCK_DELTA);
        }
    }

    @Nested
    @DisplayName("コンストラクターの検査")
    class Constructor {

        @ParameterizedTest(name = "増減量 {0}")
        @ValueSource(ints = {1, -1})
        @DisplayName("増減量が 0 の隣（1 と -1）なら作れる")
        void acceptsDeltaNextToZero(int delta) {
            // 操作と確認：例外にならない
            assertThatCode(() -> new StockAdjustment(new StockAdjustmentId(UUID.randomUUID()), delta, StockAdjustmentReason.ARRIVAL, null, null, null,
                    NOW, OPERATOR)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("注文 ID と注文番号の両方があれば作れる")
        void acceptsOrderIdWithOrderNumber() {
            // 操作と確認：例外にならない
            assertThatCode(() -> new StockAdjustment(new StockAdjustmentId(UUID.randomUUID()), ORDER_DELTA, StockAdjustmentReason.ORDER, null,
                    new OrderId(UUID.randomUUID()), ORDER_NUMBER, NOW, null)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("増減量が 0 なら、業務のエラー INVALID_STOCK_DELTA で拒否される")
        void rejectsZeroDelta() {
            // 操作と確認：業務のエラーで拒否される
            assertBusinessError(() -> new StockAdjustment(new StockAdjustmentId(UUID.randomUUID()), 0, StockAdjustmentReason.ARRIVAL, null, null, null,
                    NOW, OPERATOR), InventoryErrorCode.INVALID_STOCK_DELTA);
        }

        @Test
        @DisplayName("メモが 501 文字なら、プログラムの誤りとして拒否される")
        void rejectsLongMemo() {
            // 操作と確認：メモの値を含まないメッセージを持つ IllegalArgumentException で拒否される
            assertThatThrownBy(() -> new StockAdjustment(new StockAdjustmentId(UUID.randomUUID()), ARRIVAL_DELTA, StockAdjustmentReason.ARRIVAL,
                    "あ".repeat(MEMO_MAX_LENGTH + 1), null, null, NOW, OPERATOR))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("メモが 500 文字を超えている")
                    .hasMessageNotContaining("あ");
        }

        @Test
        @DisplayName("メモが 500 文字なら作れる")
        void acceptsMemoAtLimit() {
            // 操作と確認：例外にならない
            assertThatCode(() -> new StockAdjustment(new StockAdjustmentId(UUID.randomUUID()), ARRIVAL_DELTA, StockAdjustmentReason.ARRIVAL,
                    "あ".repeat(MEMO_MAX_LENGTH), null, null, NOW, OPERATOR)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("注文 ID だけあって注文番号がないと、プログラムの誤りとして拒否される")
        void rejectsOrderIdWithoutOrderNumber() {
            // 操作と確認：IllegalArgumentException で拒否される
            assertThatThrownBy(() -> new StockAdjustment(new StockAdjustmentId(UUID.randomUUID()), ORDER_DELTA, StockAdjustmentReason.ORDER, null,
                    new OrderId(UUID.randomUUID()), null, NOW, null)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("注文番号だけあって注文 ID がないと、プログラムの誤りとして拒否される")
        void rejectsOrderNumberWithoutOrderId() {
            // 操作と確認：IllegalArgumentException で拒否される
            assertThatThrownBy(() -> new StockAdjustment(new StockAdjustmentId(UUID.randomUUID()), ORDER_DELTA, StockAdjustmentReason.ORDER, null,
                    null, ORDER_NUMBER, NOW, null)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    // ============================== 確認の補助 ==============================

    /**
     * 入荷の調整が、渡した値を持つことを確認する。
     *
     * <p>確認すること（期待値は定数）：
     * <ul>
     *   <li>渡した ID</li>
     *   <li>増減量</li>
     *   <li>理由が「入荷」</li>
     *   <li>運営者</li>
     *   <li>メモ</li>
     *   <li>調整日時が現在時刻</li>
     * </ul>
     *
     * @param adjustment 確認する調整
     */
    private static void assertArrivalAdjustment(StockAdjustment adjustment) {
        assertThat(adjustment.id()).isEqualTo(ADJUSTMENT_ID);
        assertThat(adjustment.delta()).isEqualTo(ARRIVAL_DELTA);
        assertThat(adjustment.reason()).isEqualTo(StockAdjustmentReason.ARRIVAL);
        assertThat(adjustment.operator()).isEqualTo(OPERATOR);
        assertThat(adjustment.memo()).isEqualTo(ARRIVAL_MEMO);
        assertThat(adjustment.adjustedAt()).isEqualTo(NOW);
    }

    /**
     * 注文による調整（減算、またはキャンセルの戻し）が、注文の写しを持つことを確認する。
     *
     * <p>確認すること：
     * <ul>
     *   <li>調整 ID（渡した ID）</li>
     *   <li>増減量</li>
     *   <li>理由</li>
     *   <li>メモがない</li>
     *   <li>注文 ID</li>
     *   <li>注文番号（定数）</li>
     * </ul>
     *
     * @param adjustment 確認する調整
     * @param orderId    注文 ID（実行ごとに作るので、定数にできない）
     * @param delta      期待する増減量
     * @param reason     期待する理由
     */
    private static void assertOrderAdjustment(StockAdjustment adjustment, OrderId orderId, int delta, StockAdjustmentReason reason) {
        assertThat(adjustment.id()).isEqualTo(ADJUSTMENT_ID);
        assertThat(adjustment.delta()).isEqualTo(delta);
        assertThat(adjustment.reason()).isEqualTo(reason);
        assertThat(adjustment.memo()).isNull();
        assertThat(adjustment.orderId()).isEqualTo(orderId);
        assertThat(adjustment.orderNumber()).isEqualTo(ORDER_NUMBER);
    }
}
