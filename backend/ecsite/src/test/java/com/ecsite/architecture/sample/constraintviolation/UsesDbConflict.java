package com.ecsite.architecture.sample.constraintviolation;

import com.ecsite.architecture.sample.constraintviolation.common.persistence.ExampleDbConflict;

/**
 * 制約違反の例外の検査の例：例外のハンドラーが、競合の判定のクラスを使う（規則に合う）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class UsesDbConflict {

    /**
     * 競合かを返す。
     *
     * @param cause 受けた例外
     * @return 競合なら true
     */
    boolean isConflict(Throwable cause) {
        return ExampleDbConflict.isConflict(cause);
    }
}
