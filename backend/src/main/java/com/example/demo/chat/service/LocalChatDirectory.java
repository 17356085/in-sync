package com.example.demo.chat.service;

import com.example.demo.social.service.ContactPolicy;
import com.example.demo.chat.service.ChatDirectory.Profile;
import com.example.demo.user.service.RelationshipAccountLock;
import com.example.demo.user.service.UserProfileService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "app.chat.owner", havingValue = "local", matchIfMissing = true)
public class LocalChatDirectory implements ChatDirectory {
    private final ContactPolicy contacts;
    private final UserProfileService profiles;
    private final RelationshipAccountLock accountLocks;

    public LocalChatDirectory(ContactPolicy contacts, UserProfileService profiles, RelationshipAccountLock accountLocks) {
        this.contacts = contacts;
        this.profiles = profiles;
        this.accountLocks = accountLocks;
    }

    @Override
    public void lockAccounts(Collection<Long> accountIds) {
        contacts.lockUsers(accountIds);
    }

    @Override
    public void lockAccountForClosure(long userId) {
        accountLocks.lockClosedAccount(userId);
    }

    @Override
    public Map<Long, Profile> profiles(Collection<Long> accountIds) {
        Map<Long, Profile> people = new HashMap<>();
        profiles.getUserSummaries(accountIds).forEach((id, profile) -> {
            if (profile == null) return;
            String name = profile.displayName();
            people.put(id, new Profile(name, profile.getAvatarUrl()));
        });
        return people;
    }

    @Override
    public Map<Long, Decision> decisions(long actorId, Collection<Long> peerIds, Purpose purpose, UUID operationId) {
        Map<Long, Decision> decisions = new HashMap<>();
        for (long peer : peerIds) {
            var local = contacts.evaluate(actorId, peer);
            decisions.put(peer, new Decision(local.mutual(), local.contactAllowed(), local.blockedByActor(), null,
                    local.friend()));
        }
        return decisions;
    }
}
