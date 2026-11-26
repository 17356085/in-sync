package com.example.demo.moderation.dto;

import com.example.demo.moderation.model.ReportReason;
import com.example.demo.moderation.model.ReportStatus;
import com.example.demo.moderation.model.ReportTargetType;

import java.time.Instant;

/**
 * The private reporter view of a report deliberately excludes moderation-only
 * fields such as the reporter, reviewer, report detail, and resolution reason.
 */
public class ReportHistoryResponse {

    private Long id;
    private ReportTargetType targetType;
    private Long targetId;
    private ReportReason reason;
    private ReportStatus status;
    private Instant createdAt;
    private Instant resolvedAt;

    public ReportHistoryResponse() {
    }

    public ReportHistoryResponse(Long id,
                                 ReportTargetType targetType,
                                 Long targetId,
                                 ReportReason reason,
                                 ReportStatus status,
                                 Instant createdAt,
                                 Instant resolvedAt) {
        this.id = id;
        this.targetType = targetType;
        this.targetId = targetId;
        this.reason = reason;
        this.status = status;
        this.createdAt = createdAt;
        this.resolvedAt = resolvedAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public ReportTargetType getTargetType() {
        return targetType;
    }

    public void setTargetType(ReportTargetType targetType) {
        this.targetType = targetType;
    }

    public Long getTargetId() {
        return targetId;
    }

    public void setTargetId(Long targetId) {
        this.targetId = targetId;
    }

    public ReportReason getReason() {
        return reason;
    }

    public void setReason(ReportReason reason) {
        this.reason = reason;
    }

    public ReportStatus getStatus() {
        return status;
    }

    public void setStatus(ReportStatus status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(Instant resolvedAt) {
        this.resolvedAt = resolvedAt;
    }
}
