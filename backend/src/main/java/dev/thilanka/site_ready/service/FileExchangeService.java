package dev.thilanka.site_ready.service;

import dev.thilanka.site_ready.dto.ExchangeFileResponse;
import dev.thilanka.site_ready.entity.ExchangeFile;
import dev.thilanka.site_ready.entity.FileExchangeSettings;
import dev.thilanka.site_ready.entity.User;
import dev.thilanka.site_ready.entity.enums.UserRole;
import dev.thilanka.site_ready.repository.ExchangeFileRepository;
import dev.thilanka.site_ready.repository.FileExchangeSettingsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * File Exchange: vendors share non-document-controlled files with the operator.
 * Deliberately independent of the SSV report pipeline (no stamping, signing, versioning or audit_log).
 * Visibility and quota are per vendor company; operators (non vendor-side roles) see every company's files.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileExchangeService {

    static final long GIB = 1024L * 1024 * 1024;
    static final int MAX_FILE_SIZE_GB_CEILING = 10; // keep in sync with nginx client_max_body_size for /api/file-exchange
    static final long TOKEN_TTL_SECONDS = 60;

    private final ExchangeFileRepository fileRepository;
    private final FileExchangeSettingsRepository settingsRepository;
    private final StorageService storageService;

    Clock clock = Clock.systemUTC(); // swapped in tests
    private final SecureRandom random = new SecureRandom();
    private record Grant(UUID fileId, Instant expiresAt) {}
    // ponytail: in-memory download tokens, single API instance; move to DB/Redis if the api is scaled out
    private final Map<String, Grant> grants = new ConcurrentHashMap<>();

    // ── Upload ─────────────────────────────────────────────────────────────

    public ExchangeFileResponse upload(User user, String rawName, long size, String rawNote, InputStream in) {
        if (!user.getRole().isVendorSide()) {
            throw new AccessDeniedException("Only vendor accounts can upload to File Exchange");
        }
        if (size <= 0) throw new IllegalArgumentException("Empty file");
        FileExchangeSettings s = settings();
        if (size > s.getMaxFileSizeGb() * GIB) {
            throw new IllegalArgumentException("File exceeds the " + s.getMaxFileSizeGb() + " GB limit");
        }

        String name = cleanName(rawName);
        String note = cleanNote(rawNote);
        UUID companyId = user.getCompany().getId();
        String key = "file-exchange/" + companyId + "/" + UUID.randomUUID();

        // Stream first, outside any DB transaction (a multi-GB upload must not hold a connection)
        storageService.uploadStream(key, in, size);
        ExchangeFile saved;
        try {
            saved = fileRepository.save(ExchangeFile.builder()
                    .company(user.getCompany()).uploadedBy(user)
                    .fileName(name).sizeBytes(size).storageKey(key).note(note)
                    .uploadedAt(OffsetDateTime.now(clock))
                    .build());
        } catch (RuntimeException e) {
            storageService.delete(key); // don't orphan the object
            throw e;
        }
        log.info("File Exchange upload: {} ({} bytes) by {} [{}]", name, size, user.getEmail(), saved.getId());

        evictOverLimit(companyId, s.getMaxFiles());
        return toResponse(saved, user, s.getRetentionDays());
    }

    /** Delete the company's oldest files until within the limit. Runs after insert, so it also fixes concurrent overshoot. */
    void evictOverLimit(UUID companyId, int maxFiles) {
        List<ExchangeFile> oldestFirst = fileRepository.findByCompanyIdOrderByUploadedAtAsc(companyId);
        for (int i = 0; i < oldestFirst.size() - maxFiles; i++) {
            ExchangeFile f = oldestFirst.get(i);
            log.info("File Exchange: evicting {} [{}] (company over limit of {})", f.getFileName(), f.getId(), maxFiles);
            remove(f);
        }
    }

    // ── Read / list ────────────────────────────────────────────────────────

    public ExchangeFileResponse.ListResponse list(User user, UUID companyFilter) {
        List<ExchangeFile> files;
        if (user.getRole().isVendorSide()) {
            files = fileRepository.findByCompanyIdOrderByUploadedAtDesc(user.getCompany().getId());
        } else if (companyFilter != null) {
            files = fileRepository.findByCompanyIdOrderByUploadedAtDesc(companyFilter);
        } else {
            files = fileRepository.findAllByOrderByUploadedAtDesc();
        }
        FileExchangeSettings s = settings();
        return new ExchangeFileResponse.ListResponse(
                files.stream().map(f -> toResponse(f, user, s.getRetentionDays())).toList(),
                s.getMaxFiles(), s.getRetentionDays(), s.getMaxFileSizeGb());
    }

    public ExchangeFile get(UUID id) {
        return fileRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("File not found"));
    }

    void assertCanRead(ExchangeFile f, User user) {
        if (user.getRole().isVendorSide() && !f.getCompany().getId().equals(user.getCompany().getId())) {
            throw new AccessDeniedException("You do not have access to this file");
        }
    }

    boolean canDelete(ExchangeFile f, User user) {
        return user.getRole() == UserRole.ADMIN
                || (user.getRole().isVendorSide() && f.getCompany().getId().equals(user.getCompany().getId()));
    }

    // ── Download tokens ───────────────────────────────────────────────────
    // Large files are downloaded by plain browser navigation (native download manager, no in-memory blob),
    // which cannot carry the JWT header, so an authenticated call first mints a short-lived single-use token.

    public String createDownloadToken(UUID fileId, User user) {
        assertCanRead(get(fileId), user);
        Instant now = clock.instant();
        grants.values().removeIf(g -> g.expiresAt().isBefore(now));
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        grants.put(token, new Grant(fileId, now.plusSeconds(TOKEN_TTL_SECONDS)));
        return token;
    }

    /** Consume a token (single use) and return the file it grants. */
    public ExchangeFile redeemDownloadToken(UUID fileId, String token) {
        Grant g = token == null ? null : grants.remove(token);
        if (g == null || !g.fileId().equals(fileId) || g.expiresAt().isBefore(clock.instant())) {
            throw new AccessDeniedException("Download link expired or invalid");
        }
        return get(fileId);
    }

    public InputStream openStream(ExchangeFile f) {
        return storageService.openStream(f.getStorageKey());
    }

    // ── Delete / retention ────────────────────────────────────────────────

    public void delete(UUID id, User user) {
        ExchangeFile f = get(id);
        assertCanRead(f, user);
        if (!canDelete(f, user)) throw new AccessDeniedException("You cannot delete this file");
        log.info("File Exchange: {} deleted {} [{}]", user.getEmail(), f.getFileName(), f.getId());
        remove(f);
    }

    @Scheduled(cron = "0 15 * * * *") // hourly
    public void purgeExpired() {
        OffsetDateTime cutoff = OffsetDateTime.now(clock).minusDays(settings().getRetentionDays());
        for (ExchangeFile f : fileRepository.findByUploadedAtBefore(cutoff)) {
            log.info("File Exchange: retention expired for {} [{}]", f.getFileName(), f.getId());
            remove(f);
        }
    }

    private void remove(ExchangeFile f) {
        storageService.delete(f.getStorageKey());
        fileRepository.delete(f);
    }

    // ── Settings ──────────────────────────────────────────────────────────

    public FileExchangeSettings settings() {
        return settingsRepository.findById(FileExchangeSettings.ID)
                .orElseThrow(() -> new IllegalStateException("File Exchange settings row missing"));
    }

    public ExchangeFileResponse.Settings getSettings() {
        FileExchangeSettings s = settings();
        return new ExchangeFileResponse.Settings(s.getMaxFiles(), s.getRetentionDays(), s.getMaxFileSizeGb());
    }

    public ExchangeFileResponse.Settings updateSettings(ExchangeFileResponse.Settings req) {
        if (req.maxFiles() < 1 || req.maxFiles() > 10_000) throw new IllegalArgumentException("Max files must be 1–10000");
        if (req.retentionDays() < 1 || req.retentionDays() > 3650) throw new IllegalArgumentException("Retention must be 1–3650 days");
        if (req.maxFileSizeGb() < 1 || req.maxFileSizeGb() > MAX_FILE_SIZE_GB_CEILING) {
            throw new IllegalArgumentException("Max file size must be 1–" + MAX_FILE_SIZE_GB_CEILING + " GB");
        }
        FileExchangeSettings s = settings();
        s.setMaxFiles(req.maxFiles());
        s.setRetentionDays(req.retentionDays());
        s.setMaxFileSizeGb(req.maxFileSizeGb());
        settingsRepository.save(s);
        return getSettings();
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    static String cleanName(String raw) {
        String n = raw == null ? "" : raw;
        n = n.substring(Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\')) + 1); // base name only
        n = n.replaceAll("\\p{Cntrl}", "").trim();
        if (n.isEmpty()) n = "file";
        return n.length() > 255 ? n.substring(0, 255) : n;
    }

    private static String cleanNote(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String n = raw.replaceAll("[\\p{Cntrl}&&[^\\n]]", "").trim();
        return n.length() > 500 ? n.substring(0, 500) : n;
    }

    private ExchangeFileResponse toResponse(ExchangeFile f, User viewer, int retentionDays) {
        return new ExchangeFileResponse(
                f.getId().toString(), f.getFileName(), f.getSizeBytes(), f.getNote(),
                f.getUploadedAt(), f.getUploadedAt().plusDays(retentionDays),
                f.getUploadedBy().getFullName(),
                f.getCompany().getId().toString(), f.getCompany().getName(),
                canDelete(f, viewer));
    }
}
