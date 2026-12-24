package com.ecsite.module.order.application.checkout;

import com.ecsite.common.model.id.CartId;
import com.ecsite.common.model.id.MemberId;
import com.ecsite.common.model.id.VariantId;
import com.ecsite.common.model.value.Money;
import com.ecsite.module.order.application.OrderProperties;
import com.ecsite.module.order.application.model.CartSnapshot;
import com.ecsite.module.order.application.model.PaymentAmountRange;
import com.ecsite.module.order.application.port.CartDirectory;
import com.ecsite.module.order.application.port.PaymentDirectory;
import com.ecsite.module.order.application.port.StockDirectory;
import com.ecsite.module.order.domain.checkout.port.CheckoutRepository;
import com.ecsite.module.order.domain.order.port.OrderRepository;
import com.ecsite.module.order.domain.quote.Amounts;
import com.ecsite.module.order.domain.quote.Quote;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 注文手続きのサービスの単体テスト
 *
 * <p>同じバリアントの品目が 2 つあるカートの引当を確認する。カートは同じバリアントを 1 品目にまとめ、API の統合テストでは起こせないので、
 * カートの腐敗防止層を差し替える。
 */
class CheckoutCommandServiceTest {

    // ============================== 定数 ==============================

    /**
     * 注文手続きに進む時刻
     */
    private static final Instant NOW = Instant.parse("2026-10-07T15:00:00Z");

    /**
     * 引当の期限までの時間
     */
    private static final Duration RESERVATION_TTL = Duration.ofMinutes(15);

    /**
     * 見積もりの総額
     */
    private static final Money TOTAL = Money.of(1100);

    /**
     * 同じバリアントの 1 つ目の品目の数量
     */
    private static final int FIRST_QUANTITY = 2;

    /**
     * 同じバリアントの 2 つ目の品目の数量
     */
    private static final int SECOND_QUANTITY = 3;

    // ============================== テスト ==============================

    @Test
    @DisplayName("カートに同じバリアントの品目が 2 つあると、数量を合算して引き当てる")
    void reservesSumOfSameVariant() {
        // 準備：同じバリアントの品目が 2 つあり、注文できる会員のカート
        var memberId = new MemberId(UUID.randomUUID());
        var cartId = new CartId(UUID.randomUUID());
        var variantId = new VariantId(UUID.randomUUID());
        var lines = List.of(new CartSnapshot.Line(variantId, FIRST_QUANTITY), new CartSnapshot.Line(variantId, SECOND_QUANTITY));
        var stockDirectory = mock(StockDirectory.class);
        var service = service(new CartSnapshot(cartId, memberId, 1, lines), stockDirectory);

        // 操作：注文手続きに進む
        var checkoutId = service.start(cartId, memberId, Set.of());

        // 確認：2 つの品目の数量の合計を引き当てた
        verify(stockDirectory).reserve(checkoutId, Map.of(variantId, FIRST_QUANTITY + SECOND_QUANTITY), NOW.plus(RESERVATION_TTL));
    }

    // ============================== 準備の補助 ==============================

    /**
     * 指定したカートが注文できる見積もりになり、支払待ちの注文がないサービスを作る。
     *
     * @param cart           カートの中身
     * @param stockDirectory 在庫の腐敗防止層
     * @return 注文手続きのサービス
     */
    private static CheckoutCommandService service(CartSnapshot cart, StockDirectory stockDirectory) {
        var cartDirectory = mock(CartDirectory.class);
        when(cartDirectory.find(cart.cartId())).thenReturn(Optional.of(cart));

        // 引当の数量はカートから求め、見積もりの品目を使わないので、見積もりの品目は空にする
        var quoteQueryService = mock(QuoteQueryService.class);
        when(quoteQueryService.quote(eq(cart.lines()), eq(NOW), any()))
                .thenReturn(new Quote(List.of(), new Amounts(TOTAL, Money.ZERO, TOTAL, List.of()), Money.ZERO, true));
        var paymentDirectory = mock(PaymentDirectory.class);
        when(paymentDirectory.amountRange()).thenReturn(new PaymentAmountRange(TOTAL, TOTAL));

        var orderRepository = mock(OrderRepository.class);
        var properties = new OrderProperties(0, UUID.randomUUID(), RESERVATION_TTL, 1);
        return new CheckoutCommandService(mock(CheckoutRepository.class), orderRepository, cartDirectory, stockDirectory, paymentDirectory,
                quoteQueryService, new PendingOrderGuard(orderRepository, properties), properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }
}
