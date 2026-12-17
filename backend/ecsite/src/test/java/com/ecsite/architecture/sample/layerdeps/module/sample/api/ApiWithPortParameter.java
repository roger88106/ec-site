package com.ecsite.architecture.sample.layerdeps.module.sample.api;

import com.ecsite.architecture.sample.layerdeps.module.sample.application.port.SampleQueryPort;

/**
 * 層の依存の検査の例：api が port の入れ子の型を引数に持つ（表にない組なので規則に合わない）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class ApiWithPortParameter {

    /**
     * port の入れ子の型を受け取る。
     *
     * @param row port の入れ子の型
     */
    void accept(SampleQueryPort.Row row) {
    }
}
