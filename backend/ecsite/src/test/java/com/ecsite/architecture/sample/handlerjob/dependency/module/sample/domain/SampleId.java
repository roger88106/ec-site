package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain;

/**
 * ハンドラーとジョブの依存の検査の例：識別子の型（使ってよい）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 *
 * @param value 値
 */
public record SampleId(String value) {
}
