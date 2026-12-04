package com.ecsite.module.shipping.infrastructure.carrier;

import com.ecsite.module.shipping.domain.Carrier;
import com.ecsite.module.shipping.domain.DeliveryStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 状態の名前を配送状態にする表の単体テスト
 */
class CarrierStatusMappingTest {

    // ============================== テスト ==============================

    @ParameterizedTest(name = "「{0}」")
    @ValueSource(strings = {" 配達完了", "配達完了 ", "　配達完了", "配達完了　", " 　配達完了　 "})
    @DisplayName("DC-523-6 状態の名前の前後に空白（半角・全角を含む）があっても、同じ配送状態に変換される")
    void resolvesNameWithSurroundingWhitespace(String name) {
        // 操作：前後に空白のある名前を変換する
        var actual = new CarrierStatusMapping().resolve(Carrier.YAMATO, name);

        // 確認：空白のない名前と同じ配送状態になる
        assertThat(actual).contains(DeliveryStatus.DELIVERED);
    }
}
