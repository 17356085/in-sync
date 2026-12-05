package com.example.demo.social.entity;

import java.io.Serializable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** Read mapping for relationship filters. SocialRepository owns mutations. */
@Entity
@Immutable
@IdClass(SocialBlock.Key.class)
@Table(name = "chat_blocks")
public class SocialBlock {
    @Id
    @Column(name = "blocker_id")
    private Long blockerId;

    @Id
    @Column(name = "blocked_id")
    private Long blockedId;

    protected SocialBlock() {}

    public record Key(Long blockerId, Long blockedId) implements Serializable {}
}
