package dev.thilanka.site_ready.repository;

import dev.thilanka.site_ready.entity.ExchangeFile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface ExchangeFileRepository extends JpaRepository<ExchangeFile, UUID> {
    List<ExchangeFile> findByCompanyIdOrderByUploadedAtDesc(UUID companyId);
    List<ExchangeFile> findAllByOrderByUploadedAtDesc();
    List<ExchangeFile> findByCompanyIdOrderByUploadedAtAsc(UUID companyId);
    List<ExchangeFile> findByUploadedAtBefore(OffsetDateTime cutoff);
}
