package dev.thilanka.site_ready.dto;

import dev.thilanka.site_ready.entity.AuditLog;

import java.time.OffsetDateTime;

/** One flip of a report's "PAC Issued" flag, read back from audit_log. */
public record PacEventResponse(String action, String actorName, OffsetDateTime occurredAt, String note) {
    public static PacEventResponse from(AuditLog log) {
        Object note = log.getMetadata() != null ? log.getMetadata().get("note") : null;
        return new PacEventResponse(log.getAction().name(), log.getActor().getFullName(),
                log.getOccurredAt(), note != null ? note.toString() : null);
    }
}
