package com.example.demo.user.export;

import com.example.demo.bookmarks.service.AccountBookmarkExport;
import com.example.demo.social.service.AccountSocialExport;
import com.example.demo.threads.export.AccountContentExport;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Assembles a consistent Core-owned snapshot for the account export workflow. */
@Service
public class CoreAccountDataExport {
    private final AccountIdentityExport identity;
    private final AccountContentExport content;
    private final AccountSocialExport social;
    private final AccountBookmarkExport bookmarks;

    public CoreAccountDataExport(AccountIdentityExport identity, AccountContentExport content,
            AccountSocialExport social, AccountBookmarkExport bookmarks) {
        this.identity = identity;
        this.content = content;
        this.social = social;
        this.bookmarks = bookmarks;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 15)
    public Snapshot read(long ownerId) {
        return new Snapshot(1, Instant.now(), identity.read(ownerId), content.read(ownerId), social.read(ownerId),
                bookmarks.read(ownerId));
    }

    public record Snapshot(int schemaVersion, Instant generatedAt, AccountIdentityExport.IdentityData identity,
            AccountContentExport.ContentData content, AccountSocialExport.SocialData social,
            List<AccountBookmarkExport.Bookmark> bookmarks) {}
}
