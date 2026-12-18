package com.ecsite.architecture.sample.handlerjob.naming;

import org.springframework.context.event.EventListener;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * ハンドラーとジョブの名前の検査の例：リスナーのアノテーション自体の型（メソッドにアノテーションを付けたクラスでないので、違反にならない）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@EventListener
public @interface MarkedListener {
}
