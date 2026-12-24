package com.ecsite.common.event;

import org.springframework.core.annotation.AliasFor;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.annotation.Propagation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 外部サービスを呼ぶイベントのリスナー
 *
 * <p>メールの送信のように、外部サービスを呼ぶリスナーに付ける。
 *
 * <p>外部サービスを呼ぶリスナー専用のスレッドプール（{@link #EXECUTOR}）で動く。
 * 外部サービスが遅いとき、外部サービスを呼ばないリスナーを待たせないため。
 *
 * <p>他は {@code @ApplicationModuleListener} と同じ。
 */
@ApplicationModuleListener
// 非同期の指定が 2 つになるが、ここに直接付けた方（専用のスレッドプール）が使われる
@Async(ExternalServiceListener.EXECUTOR)
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ExternalServiceListener {

    /**
     * 外部サービスを呼ぶリスナーのスレッドプールの Bean の名前
     */
    String EXECUTOR = "externalServiceExecutor";

    /**
     * トランザクションの伝播
     *
     * @return 伝播。既定は新しいトランザクション
     */
    @AliasFor(annotation = ApplicationModuleListener.class, attribute = "propagation")
    Propagation propagation() default Propagation.REQUIRES_NEW;
}
