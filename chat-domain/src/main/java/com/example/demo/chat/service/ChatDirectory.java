package com.example.demo.chat.service;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface ChatDirectory {
    void lockAccounts(Collection<Long> accountIds);

    /** Locks a retained account row/bucket for Core account-closure cleanup. */
    default void lockAccountForClosure(long accountId) {
        lockAccounts(List.of(accountId));
    }

    /** Resolves the current public profile fields needed by chat responses. */
    Map<Long, Profile> profiles(Collection<Long> accountIds);

    record Profile(String displayName, String avatarUrl) {
        public Profile {
            avatarUrl = avatarUrl == null || avatarUrl.isBlank() ? null : avatarUrl;
        }
    }

    Map<Long, Decision> decisions(long actorId, Collection<Long> peerIds, Purpose purpose, UUID operationId);

    enum Purpose { DIRECT_SEND, DIRECT_ACCEPT, GROUP_INVITE, DIRECT_DETAIL }

    /** A null expiry means the decision remains protected by the caller's local transaction locks. */
    record Decision(boolean mutual, boolean contactAllowed, boolean blockedByActor, Instant expiresAt, boolean friend) {
        public Decision(boolean mutual, boolean contactAllowed, boolean blockedByActor, Instant expiresAt) {
            this(mutual, contactAllowed, blockedByActor, expiresAt, mutual);
        }
    }
}
