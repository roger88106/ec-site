package com.ecsite.module.notification.application.port;

import com.ecsite.common.model.id.OrderId;

/**
 * 注文の腐敗防止層の port
 */
public interface OrderDirectory {

    /**
     * 注文のメールアドレスを返す。
     *
     * @param orderId 存在する注文の ID
     * @return 注文のメールアドレス
     */
    String email(OrderId orderId);
}
