package com.ecsite.module.order.application;

import com.ecsite.common.model.id.MemberId;
import com.ecsite.common.model.id.OrderId;
import com.ecsite.common.model.value.Money;
import com.ecsite.common.paging.PageRequest;
import com.ecsite.common.paging.PageResult;
import com.ecsite.module.order.application.model.PaymentSnapshot;
import com.ecsite.module.order.application.model.view.OrderDetailView;
import com.ecsite.module.order.application.model.view.OrderListItemView;
import com.ecsite.module.order.application.model.view.OrderPayment;
import com.ecsite.module.order.application.model.view.OrderSummaryView;
import com.ecsite.module.order.application.port.OrderQueryRepository;
import com.ecsite.module.order.application.port.PaymentDirectory;
import com.ecsite.module.order.application.port.ShippingDirectory;
import com.ecsite.module.order.domain.order.Order;
import com.ecsite.module.order.domain.order.OrderStatus;
import com.ecsite.module.order.domain.order.port.OrderRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 注文の照会のサービスの単体テスト
 *
 * <p>支払の期限を返すか（支払待ちで、支払の記録がある）の判定と、会員の支払待ちの注文の一覧に、
 * ID を読んだ後に作られた注文を含めないことを確認する。
 *
 * <p>支払の記録がない支払待ちの注文は API から作れず、ID を読んだ後の注文の作成は API からは時点を合わせられないので、
 * 決済の腐敗防止層とリポジトリを差し替えて確認する。
 */
class OrderQueryServiceTest {

    // ============================== 定数 ==============================

    /**
     * 注文 ID
     */
    private static final OrderId ORDER_ID = new OrderId(UUID.randomUUID());

    /**
     * 注文日時
     */
    private static final Instant ORDERED_AT = Instant.parse("2026-10-07T15:00:00Z");

    /**
     * 支払の期限
     */
    private static final Instant DEADLINE = ORDERED_AT.plus(Duration.ofMinutes(30));

    // ============================== Bean ==============================

    /**
     * 注文リポジトリ
     */
    private final OrderRepository orderRepository = mock(OrderRepository.class);

    /**
     * 注文の一覧のクエリリポジトリ
     */
    private final OrderQueryRepository orderQueryRepository = mock(OrderQueryRepository.class);

    /**
     * 決済の腐敗防止層
     */
    private final PaymentDirectory paymentDirectory = mock(PaymentDirectory.class);

    /**
     * テスト対象
     */
    private final OrderQueryService service = new OrderQueryService(orderRepository, orderQueryRepository,
            paymentDirectory, mock(ShippingDirectory.class));

    // ============================== テスト ==============================

    @Test
    @DisplayName("支払待ちで支払の記録がある注文は、一覧でも詳細でも支払待ちにする")
    void awaitsPaymentWhenPendingWithPayment() {
        // 準備：支払の記録がある支払待ちの注文
        givenOrder(OrderStatus.PENDING_PAYMENT);
        givenPayment();

        // 操作：一覧と詳細を取得する
        var item = listOrders().items().getFirst();
        var detail = service.get(ORDER_ID);

        // 確認：どちらも支払待ち
        assertThat(item.awaitingPayment()).isTrue();
        assertThat(detail.awaitingPayment()).isTrue();
    }

    @Test
    @DisplayName("支払待ちでも支払の記録がない注文は、一覧でも詳細でも支払待ちにしない")
    void doesNotAwaitPaymentWithoutPayment() {
        // 準備：支払の記録がない支払待ちの注文
        givenOrder(OrderStatus.PENDING_PAYMENT);

        // 操作：一覧と詳細を取得する
        var item = listOrders().items().getFirst();
        var detail = service.get(ORDER_ID);

        // 確認：どちらも支払待ちでない
        assertThat(item.awaitingPayment()).isFalse();
        assertThat(detail.awaitingPayment()).isFalse();
    }

    @ParameterizedTest(name = "「{0}」")
    @EnumSource(value = OrderStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "PENDING_PAYMENT")
    @DisplayName("支払待ちでない状態の注文は、支払の記録があっても支払待ちにしない")
    void doesNotAwaitPaymentUnlessPending(OrderStatus status) {
        // 準備：支払の記録がある、支払待ちでない注文
        givenOrder(status);
        givenPayment();

        // 操作：一覧と詳細を取得する
        var item = listOrders().items().getFirst();
        var detail = service.get(ORDER_ID);

        // 確認：どちらも支払待ちでない
        assertThat(item.awaitingPayment()).isFalse();
        assertThat(detail.awaitingPayment()).isFalse();
    }

    @Test
    @DisplayName("会員の支払待ちの注文の一覧は、ID を読んだ後に作られた支払待ちの注文を含めない")
    void excludesOrderCreatedAfterIdsWereRead() {
        // 準備：ID の検索は 1 件、注文の検索は後に作られた注文を含む 2 件を返す
        var memberId = new MemberId(UUID.randomUUID());
        var read = orderOf(ORDER_ID, OrderStatus.PENDING_PAYMENT);
        var createdLater = orderOf(new OrderId(UUID.randomUUID()), OrderStatus.PENDING_PAYMENT);
        when(orderRepository.findPendingIdsByMemberId(memberId)).thenReturn(List.of(ORDER_ID));
        when(orderRepository.findPendingByMemberId(memberId)).thenReturn(List.of(createdLater, read));

        // 操作：支払待ちの注文の一覧を取得する
        var details = service.listPendingForMember(memberId);

        // 確認：ID の検索で読んだ注文だけ
        assertThat(details).extracting(OrderDetailView::id).containsExactly(ORDER_ID);
    }

    // ============================== 準備の補助 ==============================

    /**
     * 指定した状態の注文を、一覧と詳細の取得元に用意する。
     */
    private void givenOrder(OrderStatus status) {
        var summary = new OrderSummaryView(ORDER_ID, "20261008-000001", ORDERED_AT, "山田 太郎", Money.of(3000), status);
        when(orderQueryRepository.findOrders(any(), any())).thenReturn(new PageResult<>(List.of(summary), 1, 20, 1));
        var order = orderOf(ORDER_ID, status);
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));
    }

    /**
     * ID と状態だけを持つ注文を作る。
     */
    private static Order orderOf(OrderId id, OrderStatus status) {
        var order = mock(Order.class);
        when(order.id()).thenReturn(id);
        when(order.status()).thenReturn(status);
        return order;
    }

    /**
     * 注文の支払を用意する。
     */
    private void givenPayment() {
        when(paymentDirectory.find(anyCollection()))
                .thenReturn(Map.of(ORDER_ID, new PaymentSnapshot(OrderPayment.Status.UNPAID, DEADLINE, true)));
    }

    /**
     * 会員の注文の一覧を取得する。
     */
    private PageResult<OrderListItemView> listOrders() {
        return service.listForMember(new MemberId(UUID.randomUUID()), PageRequest.of(1, 20));
    }
}
