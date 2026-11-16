package dev.thilanka.site_ready.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record ExchangeFileResponse(
        String id,
        String fileName,
        long sizeBytes,
        String note,
        OffsetDateTime uploadedAt,
        OffsetDateTime expiresAt,
        String uploadedByName,
        String companyId,
        String companyName,
        boolean canDelete
) {
    /** List payload: files plus the limits the UI needs for its warnings. */
    public record ListResponse(List<ExchangeFileResponse> files, int maxFiles, int retentionDays, int maxFileSizeGb) {}

    public record Settings(int maxFiles, int retentionDays, int maxFileSizeGb) {}
}
