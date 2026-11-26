export type UserRole = 'VENDOR' | 'ENGINEER' | 'MANAGER' | 'ADMIN' | 'VENDOR_MANAGER';

export type ReportStatus =
  | 'PENDING_REVIEW'
  | 'APPROVED'
  | 'CONDITIONALLY_APPROVED'
  | 'REJECTED'
  | 'RESUBMISSION_REQUIRED';

export type Responsibility = 'VENDOR' | 'ENGINEER' | 'CLOSED';

// export interface AuthResponse {
//   token: string | null;
//   userId: string;
//   email: string;
//   fullName: string;
//   role: UserRole;
//   active: boolean;
//   message?: string | null;
//   /** Admin endpoint repurposes 'message' field for company */
//   company?: string;
// }

export interface ReportResponse {
  id: string;
  siteId: string;
  project: string;
  rat: string;
  namingKey: string;
  currentVersion: number;
  currentStatus: ReportStatus;
  currentResponsibility: Responsibility;
  assignedEngineerName: string | null;
  assignedEngineerId: string | null;
  vendorId: string;
  vendorName: string;
  vendorCompany: string;
  createdAt: string;
  updatedAt: string;
  // Latest version
  latestVersionId: string | null;
  contentType: string | null;
  sha256Hash: string | null;
  padesSignatureId: string | null;
  uploadedAt: string | null;
  reviewStatus: ReportStatus | null;
  reviewerNotes: string | null;
  conditions: string | null;
  reviewerName: string | null;
  // PAC (Preliminary Acceptance Certificate) — only populated for ADMIN / MANAGER / VENDOR_MANAGER
  pacIssued?: boolean | null;
  pacIssuedAt?: string | null;
  pacIssuedByName?: string | null;
}

export interface PacEvent {
  action: 'PAC_ISSUED' | 'PAC_REVOKED';
  actorName: string;
  occurredAt: string;
  note: string | null;
}

// export interface PageResponse<T> {
//   content: T[];
//   totalElements: number;
//   totalPages: number;
//   number: number;
//   size: number;
// }

export interface PageResponse<T> {
  content: T[];
  // Flat format (standard Spring Page)
  totalElements?: number;
  totalPages?: number;
  number?: number;
  size?: number;
  // Nested format (VIA_DTO mode)
  page?: {
    totalElements: number;
    totalPages: number;
    number: number;
    size: number;
  };
}

export interface EngineerOption {
  userId: string;
  fullName: string;
  email: string;
  company: string;
}

export const STATUS_LABELS: Record<ReportStatus, string> = {
  PENDING_REVIEW:          'Pending Review',
  APPROVED:                'Approved',
  CONDITIONALLY_APPROVED:  'Conditionally Approved',
  REJECTED:                'Rejected',
  RESUBMISSION_REQUIRED:   'Resubmission Required',
};

export const STATUS_BADGE_CLASS: Record<ReportStatus, string> = {
  PENDING_REVIEW:          'badge badge-info badge-outline',
  APPROVED:                'badge badge-success',
  CONDITIONALLY_APPROVED:  'badge badge-success badge-outline',
  REJECTED:                'badge badge-error',
  RESUBMISSION_REQUIRED:   'badge badge-warning badge-outline',
};

export interface VersionResponse {
  id: string;
  versionNumber: number;
  originalFilename: string;
  contentType: string;
  sha256Hash: string;
  padesSignatureId: string | null;
  uploaderName: string;
  uploaderCompany: string;
  uploaderRole: string;
  uploadedAt: string;
  statusAtUpload: string;
  reviewStatus: string | null;
  reviewerNotes: string | null;
  conditions: string | null;
  reviewerName: string | null;
  reviewerRole: string | null;
  reviewedAt: string | null;
  hasStampedPdf: boolean;
  hasReviewedPdf: boolean;
  pageDiff: PageDiff | null;
  reviewerPageDiff: PageDiff | null;
}

export type VerificationMatch = 'STAMPED_UPLOAD' | 'REVIEWED' | 'ORIGINAL' | 'NONE';

export interface VerificationResponse {
  versionId: string;
  siteId: string;
  project: string;
  rat: string;
  versionNumber: number;
  latestVersion: number;
  currentStatus: ReportStatus;
  vendorCompany: string | null;
  uploadedAt: string;
  sha256Hash: string;
  padesSignatureId: string | null;
  reviewStatus: ReportStatus | null;
  reviewedAt: string | null;
  match: VerificationMatch | null;
}

export type CompanyType = 'VENDOR' | 'TELCO' | 'CONTRACTOR';

export interface CompanyResponse {
  id: string;
  name: string;
  shortName: string;
  type: CompanyType;
  country: string | null;
  contactEmail: string | null;
  notes: string | null;
  active: boolean;
  createdAt: string;
}

export interface CompanyRequest {
  name: string;
  shortName: string;
  type: CompanyType;
  country?: string;
  contactEmail?: string;
  notes?: string;
}

// Update AuthResponse
export interface AuthResponse {
  token: string | null;
  userId: string;
  email: string;
  fullName: string;
  role: UserRole;
  active: boolean;
  message?: string | null;
  companyId: string;
  companyName: string;
  companyType: CompanyType;
}

export interface PageDiff {
  totalPagesOld: number;
  totalPagesNew: number;
  addedPages: number[];
  deletedPages: number[];
  modifiedPages: number[];
  newAnnotationsByPage: Record<number, number>;
  hasDeletions: boolean;
  hasModifications: boolean;
  summary: string;
}

export interface EngineerStatsResponse {
  engineerId: string;
  engineerName: string;
  engineerEmail: string;
  companyName: string;
  totalReports: number;
  pendingReview: number;
  resubmissionRequired: number;
  approved: number;
  conditionallyApproved: number;
  totalApproved: number;
  rejected: number;
  avgReviewHours: number | null;
  longestPendingDays: number | null;
  longestPendingReport: string | null;
  longestPendingReportId: string | null;
}

export interface VendorStatsResponse {
  vendorId: string;
  vendorName: string;
  vendorEmail: string;
  role: UserRole;
  totalReports: number;
  pendingReview: number;
  resubmissionRequired: number;
  approved: number;
  conditionallyApproved: number;
  totalApproved: number;
  rejected: number;
  avgResubmissionHours: number | null;
  oldestResubmissionDays: number | null;
  oldestResubmissionReport: string | null;
  oldestResubmissionReportId: string | null;
}

export interface EngineerPendingResponse {
  engineerId: string | null; // null = not assigned
  engineerName: string;
  pendingCount: number;
  oldestPendingDays: number;
  oldestPendingReport: string;
  oldestPendingReportId: string;
}

export interface EngineerRankResponse {
  rank: number | null;
  totalRanked: number;
  totalEngineers: number;
  myAvgReviewHours: number | null;
  engineerAboveName: string | null;
  engineerAboveAvgHours: number | null;
  engineerBelowName: string | null;
  engineerBelowAvgHours: number | null;
  percentile: number | null;
}

export interface Breakdown{
  label: string,
  count: number,
}

export interface PendingBreakdown{
  versions: Breakdown[],
  rats: Breakdown[],
  vendors?: Breakdown[],
  engineers?: Breakdown[]
}

// ── File Exchange (non-document-controlled vendor → operator files) ──
export interface ExchangeFile {
  id: string;
  fileName: string;
  sizeBytes: number;
  note: string | null;
  uploadedAt: string;
  expiresAt: string;
  uploadedByName: string;
  companyId: string;
  companyName: string;
  canDelete: boolean;
}

export interface ExchangeFileList {
  files: ExchangeFile[];
  maxFiles: number;
  retentionDays: number;
  maxFileSizeGb: number;
}

export interface FileExchangeSettings {
  maxFiles: number;
  retentionDays: number;
  maxFileSizeGb: number;
}
