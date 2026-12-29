package dev.thilanka.site_ready.repository;

import dev.thilanka.site_ready.entity.Report;
import dev.thilanka.site_ready.entity.User;
import dev.thilanka.site_ready.entity.enums.ReportStatus;
import dev.thilanka.site_ready.entity.enums.Responsibility;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReportRepository extends JpaRepository<Report, UUID> , JpaSpecificationExecutor<Report> {
    Optional<Report> findByNamingKeyAndDeletedFalse(String namingKey);

    boolean existsByNamingKeyAndDeletedFalse(String namingKey);

    // Engineer dashboard — reports assigned to me
    Page<Report> findByAssignedEngineerIdAndCurrentResponsibilityAndDeletedFalse(
            UUID engineerId, Responsibility responsibility, Pageable pageable);

    Page<Report> findByAssignedEngineerIdAndDeletedFalse(UUID engineerId, Pageable pageable);

    // list version for stats computation
    List<Report> findByAssignedEngineerIdAndDeletedFalse(UUID engineerId);

    // For manager queue across multiple engineers
    Page<Report> findByAssignedEngineerIdInAndDeletedFalse(List<UUID> engineerIds, Pageable pageable);

    // Vendor dashboard — reports I created
    Page<Report> findByCreatedByVendorIdAndDeletedFalse(UUID vendorId, Pageable pageable);
    List<Report> findByCreatedByVendorIdAndDeletedFalse(UUID vendorId);

    List<Report> findByVendorCompanyIdAndCurrentStatusAndDeletedFalse(UUID companyId, ReportStatus status);

    // Conditional flip: 0 rows means the flag was already in the requested state (or the report is gone),
    // which makes "never issue a PAC twice" safe under concurrent admins. Bulk update also skips @PreUpdate,
    // so updatedAt (Last Update / search ordering) is left untouched.
    @Modifying(clearAutomatically = true)
    @Query("""
        UPDATE Report r SET r.pacIssued = :issued, r.pacIssuedAt = :at, r.pacIssuedBy = :by
        WHERE r.id = :id AND r.pacIssued <> :issued AND r.deleted = false
        """)
    int updatePacIssued(@Param("id") UUID id, @Param("issued") boolean issued,
                        @Param("at") OffsetDateTime at, @Param("by") User by);

    // Vendor withdrawal: only an unreviewed V1 qualifies. 0 rows = already reviewed, past V1, or gone.
    // Status is bound as a parameter: an inline enum literal renders as '...'::ReportStatus, which Postgres rejects.
    @Modifying(clearAutomatically = true)
    @Query("""
        UPDATE Report r SET r.deleted = true, r.deletedAt = :at, r.deletedBy = :by
        WHERE r.id = :id AND r.deleted = false AND r.currentVersion = 1 AND r.currentStatus = :pending
        """)
    int withdrawIfStatus(@Param("id") UUID id, @Param("at") OffsetDateTime at, @Param("by") User by,
                         @Param("pending") ReportStatus pending);

    // Review takes a row lock so a concurrent withdrawal can't be overwritten by the review's save
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Report r WHERE r.id = :id")
    Optional<Report> findLockedById(@Param("id") UUID id);

    // Project picker on the search page, optionally limited to one vendor company
    @Query("""
        SELECT DISTINCT r.project FROM Report r
        WHERE r.deleted = false
          AND (:vendorCompanyId IS NULL OR r.vendorCompany.id = :vendorCompanyId)
        ORDER BY r.project
        """)
    List<String> findDistinctProjects(@Param("vendorCompanyId") UUID vendorCompanyId);

    // Search / export — flexible filters
    @Query("""
        SELECT r FROM Report r
        WHERE r.deleted = false
          AND (:siteId IS NULL OR LOWER(r.siteId) LIKE LOWER(CONCAT('%', :siteId, '%')))
          AND (:project IS NULL OR LOWER(r.project) LIKE LOWER(CONCAT('%', :project, '%')))
          AND (:status IS NULL OR r.currentStatus = :status)
          AND (:engineerId IS NULL OR r.assignedEngineer.id = :engineerId)
          AND (:vendorId IS NULL OR r.createdByVendor.id = :vendorId)
        ORDER BY r.updatedAt DESC
        """)
    Page<Report> search(
            @Param("siteId") String siteId,
            @Param("project") String project,
            @Param("status") ReportStatus status,
            @Param("engineerId") UUID engineerId,
            @Param("vendorId") UUID vendorId,
            Pageable pageable
    );

    // All reports for export (no pagination)
    @Query("""
            SELECT r FROM Report r
            WHERE r.deleted = false
              AND (:siteId IS NULL OR LOWER(r.siteId) LIKE LOWER(CONCAT('%', :siteId, '%')))
              AND (:project IS NULL OR LOWER(r.project) LIKE LOWER(CONCAT('%', :project, '%')))
              AND (:status IS NULL OR r.currentStatus = :status)
              AND (:engineerId IS NULL OR r.assignedEngineer.id = :engineerId)
              AND (:vendorId IS NULL OR r.createdByVendor.id = :vendorId)
            ORDER BY r.siteId, r.project
            """)
    List<Report> searchAll(
            @Param("siteId") String siteId,
            @Param("project") String project,
            @Param("status") ReportStatus status,
            @Param("engineerId") UUID engineerId,
            @Param("vendorId") UUID vendorId
    );
}
