package com.ecsite.module.payment.domain.payment;

import com.ecsite.common.model.value.Money;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 支払 1 回の金額の範囲の単体テスト
 *
 * <p>決済で受け付ける範囲の下限と上限の値と、作れる範囲と作れない範囲を確認する。
 */
class PaymentAmountRangeTest {

    // ============================== テスト ==============================

    @Test
    @DisplayName("BR-518-1 範囲の下限は 50 円、上限は 99,999,999 円である")
    void hasMinAndMax() {
        // 操作：決済の範囲を取る
        var range = PaymentAmountRange.STANDARD;

        // 確認：下限と上限
        assertThat(range.min()).isEqualTo(Money.of(50));
        assertThat(range.max()).isEqualTo(Money.of(99_999_999));
    }

    @Test
    @DisplayName("下限が上限より大きい範囲は作れない")
    void rejectsMinGreaterThanMax() {
        // 操作と確認：下限が上限より 1 円大きいと例外
        assertThatThrownBy(() -> new PaymentAmountRange(Money.of(101), Money.of(100)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("下限と上限が同じ範囲は作れる")
    void allowsMinEqualToMax() {
        // 操作：下限と上限に同じ金額を指定する
        var range = new PaymentAmountRange(Money.of(100), Money.of(100));

        // 確認：下限と上限
        assertThat(range.min()).isEqualTo(Money.of(100));
        assertThat(range.max()).isEqualTo(Money.of(100));
    }
}
