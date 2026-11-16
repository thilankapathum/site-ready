package dev.thilanka.site_ready.service;

import dev.thilanka.site_ready.dto.ExchangeFileResponse;
import dev.thilanka.site_ready.entity.Company;
import dev.thilanka.site_ready.entity.ExchangeFile;
import dev.thilanka.site_ready.entity.FileExchangeSettings;
import dev.thilanka.site_ready.entity.User;
import dev.thilanka.site_ready.entity.enums.CompanyType;
import dev.thilanka.site_ready.entity.enums.UserRole;
import dev.thilanka.site_ready.repository.ExchangeFileRepository;
import dev.thilanka.site_ready.repository.FileExchangeSettingsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FileExchangeServiceTest {

    private final ExchangeFileRepository files = mock(ExchangeFileRepository.class);
    private final FileExchangeSettingsRepository settingsRepo = mock(FileExchangeSettingsRepository.class);
    private final StorageService storage = mock(StorageService.class);
    private final FileExchangeService service = new FileExchangeService(files, settingsRepo, storage);

    private final Instant now = Instant.parse("2026-11-12T00:00:00Z");
    private final Company zte = Company.builder().id(UUID.randomUUID()).name("ZTE").type(CompanyType.VENDOR).build();
    private final Company nokia = Company.builder().id(UUID.randomUUID()).name("Nokia").type(CompanyType.VENDOR).build();
    private final User zteVendor = User.builder().id(UUID.randomUUID()).fullName("Z").email("z@x").company(zte).role(UserRole.VENDOR).build();
    private final User nokiaVendor = User.builder().id(UUID.randomUUID()).fullName("N").email("n@x").company(nokia).role(UserRole.VENDOR).build();
    private final User engineer = User.builder().id(UUID.randomUUID()).fullName("E").email("e@x").company(nokia).role(UserRole.ENGINEER).build();

    @BeforeEach
    void setUp() {
        service.clock = Clock.fixed(now, ZoneOffset.UTC);
        when(settingsRepo.findById(FileExchangeSettings.ID))
                .thenReturn(Optional.of(new FileExchangeSettings(1, 2, 90, 5)));
        when(files.save(any())).thenAnswer(inv -> {
            ExchangeFile f = inv.getArgument(0);
            f.setId(UUID.randomUUID());
            return f;
        });
    }

    private ExchangeFile file(Company c, int daysOld) {
        return ExchangeFile.builder().id(UUID.randomUUID()).company(c).uploadedBy(zteVendor)
                .fileName("f" + daysOld).sizeBytes(1).storageKey("k" + daysOld)
                .uploadedAt(OffsetDateTime.ofInstant(now, ZoneOffset.UTC).minusDays(daysOld)).build();
    }

    @Test
    void uploadEvictsOldestWhenOverLimit() {
        ExchangeFile oldest = file(zte, 10), mid = file(zte, 5), newest = file(zte, 0);
        when(files.findByCompanyIdOrderByUploadedAtAsc(zte.getId())).thenReturn(List.of(oldest, mid, newest));

        service.upload(zteVendor, "C:\\path\\log.zip", 3, " note ", new ByteArrayInputStream(new byte[3]));

        verify(storage).uploadStream(startsWith("file-exchange/" + zte.getId() + "/"), any(), eq(3L));
        verify(files).save(argThat(f -> f.getFileName().equals("log.zip") && f.getNote().equals("note")));
        verify(storage).delete("k10");
        verify(files).delete(oldest);
        verify(files, never()).delete(mid);
    }

    @Test
    void uploadRejectsOperatorsAndOversize() {
        assertThrows(AccessDeniedException.class,
                () -> service.upload(engineer, "a", 1, null, new ByteArrayInputStream(new byte[1])));
        assertThrows(IllegalArgumentException.class,
                () -> service.upload(zteVendor, "a", 5 * FileExchangeService.GIB + 1, null, java.io.InputStream.nullInputStream()));
        verifyNoInteractions(storage);
    }

    @Test
    void settingsRejectFileSizeAboveCeiling() {
        assertThrows(IllegalArgumentException.class,
                () -> service.updateSettings(new ExchangeFileResponse.Settings(100, 90, 11)));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateSettings(new ExchangeFileResponse.Settings(100, 90, 0)));
    }

    @Test
    void purgeDeletesOnlyFilesPastRetention() {
        ExchangeFile old = file(zte, 91);
        when(files.findByUploadedAtBefore(OffsetDateTime.ofInstant(now, ZoneOffset.UTC).minusDays(90)))
                .thenReturn(List.of(old));

        service.purgeExpired();

        verify(storage).delete("k91");
        verify(files).delete(old);
        verify(files, times(1)).delete(any(ExchangeFile.class));
    }

    @Test
    void vendorFromAnotherCompanyIsDenied() {
        ExchangeFile f = file(zte, 1);
        when(files.findById(f.getId())).thenReturn(Optional.of(f));

        assertThrows(AccessDeniedException.class, () -> service.createDownloadToken(f.getId(), nokiaVendor));
        assertThrows(AccessDeniedException.class, () -> service.delete(f.getId(), nokiaVendor));
        assertThrows(AccessDeniedException.class, () -> service.delete(f.getId(), engineer)); // operators view only
        assertNotNull(service.createDownloadToken(f.getId(), engineer));
    }

    @Test
    void downloadTokenIsSingleUseAndExpires() {
        ExchangeFile f = file(zte, 1);
        when(files.findById(f.getId())).thenReturn(Optional.of(f));

        String t = service.createDownloadToken(f.getId(), zteVendor);
        assertThrows(AccessDeniedException.class, () -> service.redeemDownloadToken(UUID.randomUUID(), t)); // wrong file burns it
        String t2 = service.createDownloadToken(f.getId(), zteVendor);
        assertSame(f, service.redeemDownloadToken(f.getId(), t2));
        assertThrows(AccessDeniedException.class, () -> service.redeemDownloadToken(f.getId(), t2)); // reused

        String t3 = service.createDownloadToken(f.getId(), zteVendor);
        service.clock = Clock.offset(service.clock, Duration.ofSeconds(FileExchangeService.TOKEN_TTL_SECONDS + 1));
        assertThrows(AccessDeniedException.class, () -> service.redeemDownloadToken(f.getId(), t3));
    }
}
