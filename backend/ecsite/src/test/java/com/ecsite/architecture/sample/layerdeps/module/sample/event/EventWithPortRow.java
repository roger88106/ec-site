package com.ecsite.architecture.sample.layerdeps.module.sample.event;

import com.ecsite.architecture.sample.layerdeps.module.sample.application.port.SampleQueryPort;

/**
 * 層の依存の検査の例：event の型が port の入れ子の型を項目に持つ（表にない組なので規則に合わない）
 *
 * <p>record だと項目、取得のメソッド、コンストラクターの 3 か所に依存が出て、違反が 1 件にならないので、項目 1 つの class にする。
 * 構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class EventWithPortRow {

    /**
     * port の入れ子の型
     */
    SampleQueryPort.Row row;
}
