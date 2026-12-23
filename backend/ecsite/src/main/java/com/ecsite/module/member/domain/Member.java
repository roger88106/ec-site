package com.ecsite.module.member.domain;

import com.ecsite.common.model.id.MemberId;
import com.ecsite.common.model.value.BoundedText;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NonNull;
import lombok.experimental.Accessors;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

import java.time.Instant;

/**
 * 会員
 *
 * <p>IdP のアカウントと、EC の会員 ID の対応。
 */
@Getter
@Accessors(fluent = true)
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@AggregateRoot
public final class Member {

    /**
     * IdP のアカウントの ID の最大の文字数
     *
     * <p>DB の列の長さと同じ。
     */
    public static final int IDP_SUBJECT_MAX_LENGTH = 255;

    /**
     * 会員 ID
     */
    @Identity
    @EqualsAndHashCode.Include
    private final MemberId id;

    /**
     * IdP のアカウントの ID（token の subject）
     */
    private final String idpSubject;

    /**
     * 登録日時（会員を作った日時）
     */
    private final Instant createdAt;

    /**
     * 会員を作る。
     *
     * @param id         会員 ID
     * @param idpSubject IdP のアカウントの ID。空と空白だけは不可で、上限以内
     * @param createdAt  登録日時
     */
    public Member(@NonNull MemberId id, @NonNull String idpSubject, @NonNull Instant createdAt) {
        // 利用者の入力でなく token の値なので、想定外の例外にする。値は例外の出力に残さない
        if (!BoundedText.isFilledWithin(idpSubject, IDP_SUBJECT_MAX_LENGTH)) {
            throw new IllegalArgumentException("IdP のアカウントの ID が、空か上限を超えている");
        }
        this.id = id;
        this.idpSubject = idpSubject;
        this.createdAt = createdAt;
    }
}
