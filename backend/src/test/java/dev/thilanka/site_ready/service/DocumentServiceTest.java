package dev.thilanka.site_ready.service;

import dev.thilanka.site_ready.dto.ReportResponse;
import dev.thilanka.site_ready.dto.ReviewRequest;
import dev.thilanka.site_ready.dto.UploadRequest;
import dev.thilanka.site_ready.entity.Company;
import dev.thilanka.site_ready.entity.Report;
import dev.thilanka.site_ready.entity.ReportVersion;
import dev.thilanka.site_ready.entity.User;
import dev.thilanka.site_ready.entity.enums.CompanyType;
import dev.thilanka.site_ready.entity.enums.ReportStatus;
import dev.thilanka.site_ready.entity.enums.UserRole;
import dev.thilanka.site_ready.repository.ManagerEngineerAssignmentRepository;
import dev.thilanka.site_ready.repository.ReportRepository;
import dev.thilanka.site_ready.repository.ReportVersionRepository;
import dev.thilanka.site_ready.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DocumentServiceTest {

    @Mock private ReportRepository reportRepository;
    @Mock private ReportVersionRepository versionRepository;
    @Mock private UserRepository userRepository;
    @Mock private StorageService storageService;
    @Mock private PdfStampService pdfStampService;
    @Mock private AuditWorksheetService auditWorksheetService;
    @Mock private AuditService auditService;
    @Mock private ReportAccessService reportAccessService;
    @Mock private PdfDiffService pdfDiffService;
    @Mock private ManagerEngineerAssignmentRepository managerEngineerAssignmentRepository;

    private DocumentService documentService;
    private User uploader;

    private static final byte[] XLSX_MAGIC = {0x50, 0x4B, 0x03, 0x04, 0, 0};
    private static final byte[] PDF_MAGIC = "%PDF-1.7 fake content".getBytes();

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        documentService = new DocumentService(
                reportRepository, versionRepository, userRepository, storageService,
                pdfStampService, auditWorksheetService, auditService, reportAccessService, pdfDiffService,
                managerEngineerAssignmentRepository);

        Company company = Company.builder().id(UUID.randomUUID()).name("Acme").shortName("ACME")
                .type(CompanyType.VENDOR).build();
        uploader = User.builder().id(UUID.randomUUID()).fullName("Jane Vendor").company(company)
                .role(UserRole.VENDOR).build();

        when(userRepository.findById(uploader.getId())).thenReturn(Optional.of(uploader));
        when(reportRepository.existsByNamingKeyAndDeletedFalse(anyString())).thenReturn(false);
        when(reportRepository.save(any(Report.class))).thenAnswer(inv -> {
            Report r = inv.getArgument(0);
            if (r.getId() == null) r.setId(UUID.randomUUID());
            return r;
        });
        when(versionRepository.save(any(ReportVersion.class))).thenAnswer(inv -> {
            ReportVersion v = inv.getArgument(0);
            if (v.getId() == null) v.setId(UUID.randomUUID());
            return v;
        });
        when(storageService.buildKey(any(), anyInt(), anyString(), anyString()))
                .thenAnswer(inv -> String.format("reports/%s/V%d/%s%s",
                        inv.getArgument(0), inv.getArgument(1), inv.getArgument(2), inv.getArgument(3)));
    }

    @Test
    void uploadReport_xlsxWithValidMagicBytes_succeeds() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "KY0001_Proj1_4G_V1.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", XLSX_MAGIC);
        UploadRequest request = new UploadRequest("KY0001", "Proj1", "4G", null);
        when(auditWorksheetService.appendAuditSheet(any(), any(), any(), any(), any())).thenReturn(new byte[]{1});

        ReportResponse response = documentService.uploadReport(file, request, uploader, "127.0.0.1");

        assertEquals("KY0001_Proj1_4G", response.namingKey());
        assertNull(response.padesSignatureId());
        verify(auditWorksheetService).appendAuditSheet(any(), any(), any(), any(), any());
        verify(pdfStampService, never()).stampAndSign(any(), any(), any(), any(), any(), any());
    }

    @Test
    void uploadReport_xlsxExtensionWithNonZipContent_rejected() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "KY0001_Proj1_4G_V1.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "not a zip".getBytes());
        UploadRequest request = new UploadRequest("KY0001", "Proj1", "4G", null);

        assertThrows(IllegalArgumentException.class, () ->
                documentService.uploadReport(file, request, uploader, "127.0.0.1"));
    }

    @Test
    void uploadReport_unsupportedExtension_rejected() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "KY0001_Proj1_4G_V1.docx",
                "application/msword", PDF_MAGIC);
        UploadRequest request = new UploadRequest("KY0001", "Proj1", "4G", null);

        assertThrows(IllegalArgumentException.class, () ->
                documentService.uploadReport(file, request, uploader, "127.0.0.1"));
    }

    @Test
    void uploadReport_pdfWithValidMagicBytes_stillSucceeds() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "KY0001_Proj1_4G_V1.pdf", "application/pdf", PDF_MAGIC);
        UploadRequest request = new UploadRequest("KY0001", "Proj1", "4G", null);
        when(pdfStampService.stampAndSign(any(), any(), any(), any(), any(), any()))
                .thenReturn(new PdfStampService.StampResult(new byte[]{1}, "SSV-ABC123"));
        when(versionRepository.findByReportIdOrderByVersionNumberDesc(any()))
                .thenReturn(List.of());

        ReportResponse response = documentService.uploadReport(file, request, uploader, "127.0.0.1");

        assertEquals("SSV-ABC123", response.padesSignatureId());
        verify(auditWorksheetService, never()).appendAuditSheet(any(), any(), any(), any(), any());
    }

    @Test
    void reviewReport_xlsxMatchingVendorUploadType_succeeds() throws Exception {
        UUID reportId = UUID.randomUUID();
        Report report = Report.builder().id(reportId).siteId("KY0001").project("Proj1").rat("4G")
                .createdByVendor(uploader)
                .currentStatus(ReportStatus.PENDING_REVIEW).currentVersion(1).build();
        ReportVersion version = ReportVersion.builder().id(UUID.randomUUID()).report(report)
                .versionNumber(1).uploadedBy(uploader)
                .contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .build();

        when(reportRepository.findLockedById(reportId)).thenReturn(Optional.of(report));
        when(versionRepository.findByReportIdAndVersionNumber(reportId, 1)).thenReturn(Optional.of(version));
        when(userRepository.findById(uploader.getId())).thenReturn(Optional.of(uploader));
        when(storageService.download(any())).thenReturn(new byte[]{1});
        when(auditWorksheetService.appendAuditSheet(any(), any(), any(), any(), any())).thenReturn(new byte[]{1});

        MockMultipartFile reviewedFile = new MockMultipartFile(
                "file", "KY0001_Proj1_4G_V1.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", XLSX_MAGIC);
        ReviewRequest request = new ReviewRequest(ReportStatus.APPROVED, "looks good", null);

        ReportResponse response = documentService.reviewReport(reportId, reviewedFile, request, uploader, "127.0.0.1");

        assertEquals("APPROVED", response.reviewStatus());
        verify(auditWorksheetService, times(1)).appendAuditSheet(any(), any(), any(), any(), any());
        verify(pdfStampService, never()).stampAndSign(any(), any(), any(), any(), any(), any());
    }

    @Test
    void reviewReport_typeMismatchWithVendorUpload_rejected() {
        UUID reportId = UUID.randomUUID();
        Report report = Report.builder().id(reportId).siteId("KY0001").project("Proj1").rat("4G")
                .currentStatus(ReportStatus.PENDING_REVIEW).currentVersion(1).build();
        ReportVersion version = ReportVersion.builder().id(UUID.randomUUID()).report(report)
                .versionNumber(1).uploadedBy(uploader).contentType("application/pdf").build();

        when(reportRepository.findLockedById(reportId)).thenReturn(Optional.of(report));
        when(versionRepository.findByReportIdAndVersionNumber(reportId, 1)).thenReturn(Optional.of(version));
        when(userRepository.findById(uploader.getId())).thenReturn(Optional.of(uploader));

        MockMultipartFile reviewedFile = new MockMultipartFile(
                "file", "KY0001_Proj1_4G_V1.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", XLSX_MAGIC);
        ReviewRequest request = new ReviewRequest(ReportStatus.APPROVED, null, null);

        assertThrows(IllegalArgumentException.class, () ->
                documentService.reviewReport(reportId, reviewedFile, request, uploader, "127.0.0.1"));
    }

    private Report pdfReportAssignedTo(User engineer, UUID reportId) {
        Report report = Report.builder().id(reportId).siteId("KY0001").project("Proj1").rat("4G")
                .createdByVendor(uploader).assignedEngineer(engineer)
                .currentStatus(ReportStatus.PENDING_REVIEW).currentVersion(1).build();
        ReportVersion version = ReportVersion.builder().id(UUID.randomUUID()).report(report)
                .versionNumber(1).uploadedBy(uploader).contentType("application/pdf").build();
        when(reportRepository.findLockedById(reportId)).thenReturn(Optional.of(report));
        when(versionRepository.findByReportIdAndVersionNumber(reportId, 1)).thenReturn(Optional.of(version));
        return report;
    }

    private User userWithRole(UserRole role) {
        User u = User.builder().id(UUID.randomUUID()).fullName(role.name()).company(uploader.getCompany())
                .role(role).build();
        when(userRepository.findById(u.getId())).thenReturn(Optional.of(u));
        return u;
    }

    @Test
    void reviewReport_managerOfAssignedEngineer_reviewsAsManager() throws Exception {
        UUID reportId = UUID.randomUUID();
        User engineer = userWithRole(UserRole.ENGINEER);
        User manager = userWithRole(UserRole.MANAGER);
        pdfReportAssignedTo(engineer, reportId);
        when(managerEngineerAssignmentRepository.existsByManagerIdAndEngineerId(manager.getId(), engineer.getId()))
                .thenReturn(true);
        when(storageService.download(any())).thenReturn(PDF_MAGIC);
        when(pdfStampService.stampAndSign(any(), any(), any(), any(), any(), any()))
                .thenReturn(new PdfStampService.StampResult(new byte[]{1}, "SSV-X"));

        MockMultipartFile reviewedFile = new MockMultipartFile(
                "file", "KY0001_Proj1_4G_V1.pdf", "application/pdf", PDF_MAGIC);
        ReportResponse response = documentService.reviewReport(reportId, reviewedFile,
                new ReviewRequest(ReportStatus.RESUBMISSION_REQUIRED, null, null), manager, "127.0.0.1");

        assertEquals("RESUBMISSION_REQUIRED", response.reviewStatus());
        verify(versionRepository).save(argThat(v -> v.getReviewedBy() == manager));
    }

    @Test
    void reviewReport_managerOfOtherEngineer_denied() {
        UUID reportId = UUID.randomUUID();
        User manager = userWithRole(UserRole.MANAGER);
        pdfReportAssignedTo(userWithRole(UserRole.ENGINEER), reportId);
        MockMultipartFile reviewedFile = new MockMultipartFile(
                "file", "KY0001_Proj1_4G_V1.pdf", "application/pdf", PDF_MAGIC);

        assertThrows(AccessDeniedException.class, () -> documentService.reviewReport(reportId, reviewedFile,
                new ReviewRequest(ReportStatus.APPROVED, null, null), manager, "127.0.0.1"));
    }

    @Test
    void reviewReport_managerOnUnassignedReport_denied() {
        UUID reportId = UUID.randomUUID();
        User manager = userWithRole(UserRole.MANAGER);
        pdfReportAssignedTo(null, reportId);
        MockMultipartFile reviewedFile = new MockMultipartFile(
                "file", "KY0001_Proj1_4G_V1.pdf", "application/pdf", PDF_MAGIC);

        assertThrows(AccessDeniedException.class, () -> documentService.reviewReport(reportId, reviewedFile,
                new ReviewRequest(ReportStatus.APPROVED, null, null), manager, "127.0.0.1"));
    }

    @Test
    void reviewReport_engineerNotAssigned_denied() {
        UUID reportId = UUID.randomUUID();
        User engineer = userWithRole(UserRole.ENGINEER);
        pdfReportAssignedTo(userWithRole(UserRole.ENGINEER), reportId);
        MockMultipartFile reviewedFile = new MockMultipartFile(
                "file", "KY0001_Proj1_4G_V1.pdf", "application/pdf", PDF_MAGIC);

        assertThrows(AccessDeniedException.class, () -> documentService.reviewReport(reportId, reviewedFile,
                new ReviewRequest(ReportStatus.APPROVED, null, null), engineer, "127.0.0.1"));
    }

    @Test
    void reviewReport_assignedEngineer_passesAccessCheck() {
        UUID reportId = UUID.randomUUID();
        User engineer = userWithRole(UserRole.ENGINEER);
        pdfReportAssignedTo(engineer, reportId);
        MockMultipartFile wrongType = new MockMultipartFile(
                "file", "KY0001_Proj1_4G_V1.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", XLSX_MAGIC);

        // Gets past access control and fails later on the file-type check
        assertThrows(IllegalArgumentException.class, () -> documentService.reviewReport(reportId, wrongType,
                new ReviewRequest(ReportStatus.APPROVED, null, null), engineer, "127.0.0.1"));
    }

    @Test
    void verifyMatchesOnlyExactStoredCopies() throws Exception {
        Report report = Report.builder().id(UUID.randomUUID()).siteId("KY0001").project("P1").rat("4G")
                .currentVersion(1).currentStatus(ReportStatus.APPROVED).build();
        ReportVersion v = ReportVersion.builder().id(UUID.randomUUID()).report(report).versionNumber(1)
                .stampedStorageKey("r/V1/stamped.pdf").reviewedStorageKey("r/V1/reviewed-stamped.pdf").build();
        when(versionRepository.findById(v.getId())).thenReturn(Optional.of(v));
        when(storageService.download("r/V1/stamped.pdf")).thenReturn("vendor-stamped".getBytes());
        when(storageService.download("r/V1/reviewed-stamped.pdf")).thenReturn("engineer-reviewed".getBytes());

        assertNull(documentService.verify(v.getId(), null).orElseThrow().match());
        assertEquals("STAMPED_UPLOAD", documentService.verify(v.getId(), "vendor-stamped".getBytes()).orElseThrow().match());
        assertEquals("REVIEWED", documentService.verify(v.getId(), "engineer-reviewed".getBytes()).orElseThrow().match());
        assertEquals("NONE", documentService.verify(v.getId(), "engineer-reviewed!".getBytes()).orElseThrow().match());

        // Stamping failed: key still points at the engineer's unsigned upload, which must not verify
        v.setReviewedStorageKey("r/V1/reviewed-by-engineer.pdf");
        when(storageService.download("r/V1/reviewed-by-engineer.pdf")).thenReturn("engineer-reviewed".getBytes());
        assertEquals("NONE", documentService.verify(v.getId(), "engineer-reviewed".getBytes()).orElseThrow().match());

        report.setDeleted(true);
        assertTrue(documentService.verify(v.getId(), null).isEmpty());
    }

    @Test
    void setPacIssued_enforcesApprovalAndOnlyOnce() {
        User admin = User.builder().id(UUID.randomUUID()).fullName("Ada Admin").role(UserRole.ADMIN).build();
        Report report = Report.builder().id(UUID.randomUUID()).currentVersion(1)
                .currentStatus(ReportStatus.PENDING_REVIEW).build();
        when(reportRepository.findById(report.getId())).thenReturn(Optional.of(report));

        // Not approved yet -> rejected before touching the flag
        assertThrows(IllegalStateException.class,
                () -> documentService.setPacIssued(report.getId(), true, null, admin, "ip"));
        verify(reportRepository, never()).updatePacIssued(any(), anyBoolean(), any(), any());

        // Approved -> first issue succeeds and is audited with the note
        report.setCurrentStatus(ReportStatus.APPROVED);
        when(reportRepository.updatePacIssued(eq(report.getId()), eq(true), any(), eq(admin))).thenReturn(1, 0);
        documentService.setPacIssued(report.getId(), true, " PAC-001 ", admin, "ip");
        verify(reportRepository).updatePacIssued(eq(report.getId()), eq(true), any(), eq(admin));

        // Second issue: conditional update changes nothing -> 409
        assertThrows(IllegalStateException.class,
                () -> documentService.setPacIssued(report.getId(), true, null, admin, "ip"));

        // Revoke is allowed regardless of status
        report.setCurrentStatus(ReportStatus.RESUBMISSION_REQUIRED);
        when(reportRepository.updatePacIssued(report.getId(), false, null, null)).thenReturn(1);
        assertDoesNotThrow(() -> documentService.setPacIssued(report.getId(), false, "wrong site", admin, "ip"));
    }

    @Test
    void withdrawReport_onlyUploaderOrVendorManager_onlyUnreviewedV1() {
        DocumentService svc = new DocumentService(
                reportRepository, versionRepository, userRepository, storageService,
                pdfStampService, auditWorksheetService, auditService,
                new ReportAccessService(reportRepository, versionRepository), pdfDiffService,
                managerEngineerAssignmentRepository);
        Report report = Report.builder().id(UUID.randomUUID()).namingKey("S1_P_4G").currentVersion(1)
                .currentStatus(ReportStatus.PENDING_REVIEW).createdByVendor(uploader)
                .vendorCompany(uploader.getCompany()).build();
        ReportVersion v1 = ReportVersion.builder().id(UUID.randomUUID()).report(report).versionNumber(1).build();
        when(reportRepository.findById(report.getId())).thenReturn(Optional.of(report));
        when(versionRepository.findByReportIdAndVersionNumber(report.getId(), 1)).thenReturn(Optional.of(v1));
        User colleague = User.builder().id(UUID.randomUUID()).company(uploader.getCompany())
                .role(UserRole.VENDOR).build();
        User vendorManager = User.builder().id(UUID.randomUUID()).company(uploader.getCompany())
                .role(UserRole.VENDOR_MANAGER).build();

        // Same-company vendor who didn't upload it -> denied
        assertThrows(AccessDeniedException.class,
                () -> svc.withdrawReport(report.getId(), "mistake", colleague, "ip"));
        // Reason required
        assertThrows(IllegalArgumentException.class,
                () -> svc.withdrawReport(report.getId(), "  ", uploader, "ip"));
        verify(reportRepository, never()).withdrawIfStatus(any(), any(), any(), any());

        // Uploader withdraws -> audited with the reason
        when(reportRepository.withdrawIfStatus(eq(report.getId()), any(), any(), eq(ReportStatus.PENDING_REVIEW))).thenReturn(1, 0);
        svc.withdrawReport(report.getId(), " wrong site ", uploader, "ip");
        verify(auditService).log(eq(v1), eq(uploader),
                eq(dev.thilanka.site_ready.entity.enums.AuditAction.REPORT_WITHDRAWN), eq("ip"),
                eq("reason"), eq("wrong site"), eq("namingKey"), eq("S1_P_4G"));

        // Already reviewed / past V1: conditional update changes nothing -> 409 (vendor manager passes access)
        assertThrows(IllegalStateException.class,
                () -> svc.withdrawReport(report.getId(), "mistake", vendorManager, "ip"));
    }
}
