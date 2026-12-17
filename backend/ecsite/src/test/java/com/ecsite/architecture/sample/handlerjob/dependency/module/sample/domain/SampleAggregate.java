package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain;

import org.jmolecules.ddd.annotation.AggregateRoot;

/**
 * ハンドラーとジョブの依存の検査の例：jMolecules の注釈を付けた集約
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
@AggregateRoot
public class SampleAggregate {

    /**
     * 集約の入れ子の型
     */
    public static final class Snapshot {
    }

    /**
     * 状態を変える。
     */
    public void touch() {
    }
}
