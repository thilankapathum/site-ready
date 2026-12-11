package dev.thilanka.site_ready.entity;

import dev.thilanka.site_ready.entity.enums.ReportStatus;
import dev.thilanka.site_ready.entity.enums.Responsibility;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "reports")
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class Report {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "site_id", nullable = false, length = 50)
    private String siteId;

    @Column(nullable = false)
    private String project;

    @Column(nullable = false, length = 20)
    private String rat;

    @Column(name = "naming_key", nullable = false)
    private String namingKey;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_engineer_id")
    private User assignedEngineer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_vendor_id", nullable = false)
    private User createdByVendor;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "vendor_company_id")
    private Company vendorCompany;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "current_status", nullable = false)
    private ReportStatus currentStatus;

    @Column(name = "current_version", nullable = false)
    private int currentVersion;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "current_responsibility", nullable = false)
    private Responsibility currentResponsibility;

    @OneToMany(mappedBy = "report", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    @Builder.Default
    private List<ReportVersion> versions = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Column(nullable = false)
    @Builder.Default
    private boolean deleted = false;

    @Column(name = "deleted_at")
    private OffsetDateTime deletedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "deleted_by")
    private User deletedBy;

    // Preliminary Acceptance Certificate — admin-only flag, see DocumentService.setPacIssued
    @Column(name = "pac_issued", nullable = false)
    @Builder.Default
    private boolean pacIssued = false;

    @Column(name = "pac_issued_at")
    private OffsetDateTime pacIssuedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pac_issued_by")
    private User pacIssuedBy;

    @PrePersist
    protected void onCreate() {
        createdAt = updatedAt = OffsetDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = OffsetDateTime.now();
    }

    public static String buildNamingKey(String siteId, String project, String rat) {
        return siteId + "_" + project + "_" + rat;
    }
}
