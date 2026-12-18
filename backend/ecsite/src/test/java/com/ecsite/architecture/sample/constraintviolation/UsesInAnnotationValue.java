package com.ecsite.architecture.sample.constraintviolation;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.ExceptionHandler;

/**
 * 制約違反の例外の検査の例：アノテーションの値だけに制約違反の例外を使う（{@code @ExceptionHandler} の引数）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class UsesInAnnotationValue {

    /**
     * 例外を受ける。
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    void handle() {
    }
}
