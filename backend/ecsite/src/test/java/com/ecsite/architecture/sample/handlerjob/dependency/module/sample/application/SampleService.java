package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.port.SampleRepository;

/**
 * ハンドラーとジョブの依存の検査の例：アノテーションのない service が port を使う（対象でない）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class SampleService {

    /**
     * service が使う port
     */
    SampleRepository repository;
}
