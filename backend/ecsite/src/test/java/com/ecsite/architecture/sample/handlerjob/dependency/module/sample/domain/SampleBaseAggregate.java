package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain;

import com.ecsite.common.model.base.AggregateRoot;

/**
 * ハンドラーとジョブの依存の検査の例：基底クラスを継承した集約（jMolecules の注釈を付けない）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class SampleBaseAggregate extends AggregateRoot {

    @Override
    public long version() {
        return 0;
    }
}
