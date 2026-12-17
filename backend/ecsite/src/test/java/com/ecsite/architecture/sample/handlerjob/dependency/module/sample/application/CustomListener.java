package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import org.springframework.context.event.EventListener;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * ハンドラーとジョブの依存の検査の例：独自のリスナーのアノテーション（{@code @EventListener} をメタアノテーションに持つ）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@EventListener
public @interface CustomListener {
}
