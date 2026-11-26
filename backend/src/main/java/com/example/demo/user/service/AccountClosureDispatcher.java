package com.example.demo.user.service;

import com.example.demo.chat.lifecycle.ChatAccountClosure;
import com.example.demo.moderation.service.ChatModerationClient;
import com.example.demo.notifications.service.NotificationService;
import com.example.demo.user.service.AccountClosureQueue.Job;
import com.example.demo.user.service.AccountClosureQueue.ServiceOwner;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Delivers independently acknowledged closure commands to each data owner. */
@Component
@ConditionalOnProperty(name = "app.account.closure-dispatch.enabled", havingValue = "true", matchIfMissing = true)
public class AccountClosureDispatcher {
    private static final int JOBS_PER_RUN = 10;
    private static final Logger LOG = LoggerFactory.getLogger(AccountClosureDispatcher.class);

    private final AccountClosureQueue queue;
    private final ObjectProvider<ChatAccountClosure> localChat;
    private final ObjectProvider<ChatModerationClient> standaloneChat;
    private final NotificationService notifications;

    public AccountClosureDispatcher(AccountClosureQueue queue, ObjectProvider<ChatAccountClosure> localChat,
            ObjectProvider<ChatModerationClient> standaloneChat, NotificationService notifications) {
        this.queue = queue;
        this.localChat = localChat;
        this.standaloneChat = standaloneChat;
        this.notifications = notifications;
    }

    @Scheduled(fixedDelayString = "${app.account.closure-dispatch.interval-ms:10000}", initialDelay = 5000)
    public void deliver() {
        for (int attempt = 0; attempt < JOBS_PER_RUN; attempt++) {
            var pending = queue.claim(Instant.now());
            if (pending.isEmpty()) return;
            Job job = pending.get();
            if (!job.chatCompleted()) deliverTo(job, ServiceOwner.CHAT, () -> closeChat(job.userId()));
            if (!job.notificationCompleted()) {
                deliverTo(job, ServiceOwner.NOTIFICATION, () -> notifications.closeAccount(job.userId()));
            }
            queue.release(job, Instant.now());
        }
    }

    private void closeChat(long userId) {
        ChatAccountClosure chat = localChat.getIfAvailable();
        if (chat == null) {
            standaloneChat.getObject().closeAccount(userId);
        } else {
            chat.close(userId);
        }
    }

    private void deliverTo(Job job, ServiceOwner owner, Runnable cleanup) {
        try {
            cleanup.run();
            queue.acknowledge(job, owner, Instant.now());
        } catch (RuntimeException failure) {
            LOG.warn("account_closure_delivery_failed target={} attempt={} error={}",
                    owner, job.previousAttempts() + 1, failure.getClass().getSimpleName());
        }
    }
}
