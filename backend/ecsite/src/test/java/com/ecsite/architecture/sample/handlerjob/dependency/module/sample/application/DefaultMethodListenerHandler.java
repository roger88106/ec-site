package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.port.SampleRepository;

/**
 * ハンドラーとジョブの依存の検査の例：インターフェースの default メソッドのリスナーを実装したクラスが port を使う
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class DefaultMethodListenerHandler implements DefaultMethodListener {

    /**
     * ハンドラーが使う port
     */
    SampleRepository repository;
}
