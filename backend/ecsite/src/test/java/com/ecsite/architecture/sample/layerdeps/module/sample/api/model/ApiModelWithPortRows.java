package com.ecsite.architecture.sample.layerdeps.module.sample.api.model;

import com.ecsite.architecture.sample.layerdeps.module.sample.application.port.SampleQueryPort;

import java.util.List;

/**
 * 層の依存の検査の例：api/model の型が、port の入れ子の型の一覧を項目に持つ（表にない組なので規則に合わない）
 *
 * <p>record だと項目、取得のメソッド、コンストラクターの 3 か所に依存が出て、違反が 1 件にならないので、項目 1 つの class にする。
 * 構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class ApiModelWithPortRows {

    /**
     * port の入れ子の型の一覧
     */
    List<SampleQueryPort.Row> rows;
}
