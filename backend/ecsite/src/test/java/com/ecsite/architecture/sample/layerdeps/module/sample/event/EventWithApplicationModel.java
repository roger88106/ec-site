package com.ecsite.architecture.sample.layerdeps.module.sample.event;

import com.ecsite.architecture.sample.layerdeps.module.sample.application.model.SampleModel;

/**
 * 層の依存の検査の例：event の型が application/model の型を項目に持つ（表にある組なので規則に合う）
 *
 * <p>構成の検査が違反を見つけないことを確認するための例であり、本番のコードではない。
 */
public class EventWithApplicationModel {

    /**
     * application/model の型
     */
    SampleModel model;
}
