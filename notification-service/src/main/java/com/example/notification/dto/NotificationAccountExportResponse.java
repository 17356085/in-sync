package com.example.notification.dto;

import java.time.Instant;
import java.util.List;

/** The account owner's delivered notifications, without notification internals. */
public record NotificationAccountExportResponse(List<Item> items) {
    public NotificationAccountExportResponse {
        items = List.copyOf(items);
    }

    public record Item(
            Long id,
            String type,
            String title,
            String content,
            Long threadId,
            Long targetId,
            String targetType,
            boolean read,
            Instant createdAt
    ) {
    }
}
