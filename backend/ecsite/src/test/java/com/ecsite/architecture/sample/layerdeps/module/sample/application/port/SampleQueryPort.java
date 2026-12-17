package com.ecsite.architecture.sample.layerdeps.module.sample.application.port;

/**
 * 層の依存の検査の例：入れ子の型を持つ application の port
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public interface SampleQueryPort {

    /**
     * port の入れ子の型
     *
     * @param id 識別子
     */
    record Row(String id) {
    }
}
