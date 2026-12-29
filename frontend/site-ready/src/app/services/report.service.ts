import {Injectable} from '@angular/core';
import {HttpClient, HttpParams} from '@angular/common/http';
import {map, Observable} from 'rxjs';
import {
  AuthResponse,
  PacEvent,
  PageResponse,
  ReportResponse,
  ReportStatus,
  VerificationResponse,
  VersionResponse
} from '../models/api.models';

@Injectable({
  providedIn: 'root'
})
export class ReportService {

  private readonly BASE = '/api/reports';
  private readonly USERS = '/api/users';

  constructor(private http: HttpClient) {
  }

  uploadReport(formData: FormData): Observable<ReportResponse> {
    return this.http.post<ReportResponse>(`${this.BASE}/upload`, formData);
  }

  reviewReport(reportId: string, formData: FormData): Observable<ReportResponse> {
    return this.http.post<ReportResponse>(`${this.BASE}/${reportId}/review`, formData);
  }

  downloadPdf(reportId: string, version: number): Observable<Blob> {
    return this.http.get(`${this.BASE}/${reportId}/download/${version}`, {
      responseType: 'blob',
    });
  }

  // getMyReports(page = 0, size = 20): Observable<PageResponse<ReportResponse>> {
  getMyReports(page: number, size: number): Observable<PageResponse<ReportResponse>> {
    return this.http.get<PageResponse<ReportResponse>>(`${this.BASE}/my`, {
      params: new HttpParams().set('page', page).set('size', size),
    });
  }

  search(filters: {
    siteId?: string;
    project?: string;
    rat?: string;
    status?: ReportStatus | '';
    engineerId?: string;
    vendorId?: string;
    vendorCompanyId?: string;
    pacIssued?: string;
    page?: number;
    size?: number;
  }): Observable<PageResponse<ReportResponse>> {
    let params = new HttpParams();
    if (filters.siteId)     params = params.set('siteId',     filters.siteId);
    if (filters.project)    params = params.set('project',    filters.project);
    if (filters.rat)        params = params.set('rat',        filters.rat);
    if (filters.status)     params = params.set('status',     filters.status);
    if (filters.engineerId) params = params.set('engineerId', filters.engineerId);
    if (filters.vendorId)   params = params.set('vendorId',   filters.vendorId);
    if (filters.vendorCompanyId) params = params.set('vendorCompanyId', filters.vendorCompanyId);
    if (filters.pacIssued)  params = params.set('pacIssued',  filters.pacIssued);
    params = params.set('page', filters.page ?? 0).set('size', filters.size ?? 20);
    return this.http.get<PageResponse<ReportResponse>>(`${this.BASE}/search`, { params });
  }

  // Distinct project names for the search picker (server locks vendors to their own company)
  getProjects(vendorCompanyId = ''): Observable<string[]> {
    const params = vendorCompanyId ? new HttpParams().set('vendorCompanyId', vendorCompanyId) : undefined;
    return this.http.get<string[]>(`${this.BASE}/projects`, { params });
  }

  searchQueue(filters: {
    status?: ReportStatus | '';
    page?: number;
    size?: number;
  }): Observable<PageResponse<ReportResponse>> {
    let params = new HttpParams();

    if (filters.status) {
      params = params.set('status', filters.status);
    }
    params = params.set('page', filters.page ?? 0).set('size', filters.size ?? 5);

    return this.http.get<PageResponse<ReportResponse>>(`${this.BASE}/queue/search`, { params });
  }

  exportExcel(filters: Record<string, string>): Observable<Blob> {
    const params = new HttpParams({ fromObject: filters });
    return this.http.get(`${this.BASE}/export/excel`, {
      params,
      responseType: 'blob'
    });
  }

  exportCsv(filters: Record<string, string>): Observable<Blob> {
    const params = new HttpParams({ fromObject: filters });
    return this.http.get(`${this.BASE}/export/csv`, {
      params,
      responseType: 'blob'
    });
  }

  getActiveEngineers(): Observable<AuthResponse[]> {
    return this.http.get<AuthResponse[]>(`${this.USERS}/engineers`);
  }

  getReport(reportId: string): Observable<ReportResponse> {
    return this.http.get<ReportResponse>(`${this.BASE}/${reportId}`);
  }

  getVersions(reportId: string): Observable<VersionResponse[]> {
    return this.http.get<VersionResponse[]>(`${this.BASE}/${reportId}/versions`);
  }

  assignEngineer(reportId: string, engineerId: string | null): Observable<ReportResponse> {
    let params = new HttpParams();
    if (engineerId) params = params.set('engineerId', engineerId);
    return this.http.patch<ReportResponse>(`${this.BASE}/${reportId}/assign-engineer`, null, {params});
  }

  withdrawReport(reportId: string, reason: string): Observable<void> {
    return this.http.post<void>(`${this.BASE}/${reportId}/withdraw`, {reason});
  }

  setPac(reportId: string, issued: boolean, note: string): Observable<ReportResponse> {
    return this.http.patch<ReportResponse>(`${this.BASE}/${reportId}/pac`, {issued, note});
  }

  getPacHistory(reportId: string): Observable<PacEvent[]> {
    return this.http.get<PacEvent[]>(`${this.BASE}/${reportId}/pac-history`);
  }

  downloadVersionPdf(reportId: string, versionId: string): Observable<Blob> {
    return this.http.get(`${this.BASE}/${reportId}/download-version/${versionId}`, {
      responseType: 'blob',
    });
  }

  downloadReviewedPdf(reportId: string, versionId: string): Observable<Blob> {
    return this.http.get(`${this.BASE}/${reportId}/download-version/${versionId}/reviewed`, {
      responseType: 'blob',
    });
  }

  verify(versionId: string): Observable<VerificationResponse> {
    return this.http.get<VerificationResponse>(`${this.BASE}/verify/${versionId}`);
  }

  verifyFile(versionId: string, file: File): Observable<VerificationResponse> {
    const fd = new FormData();
    fd.append('file', file);
    return this.http.post<VerificationResponse>(`${this.BASE}/verify/${versionId}`, fd);
  }

  getReportCountByStatus(status: string, role: string, userId: string): Observable<number> {
    let params = new HttpParams().set('page', 0).set('size', 1).set('status', status);
    if (role === 'VENDOR') {
      params = params.set('vendorId', userId);
    } else {
      params = params.set('engineerId', userId);
    }
    return this.http.get<PageResponse<ReportResponse>>(`${this.BASE}/search`, {params}).pipe(
      map(page => this.getTotal(page))
    );
  }

  private getTotal(page: PageResponse<any>): number {
    return page.totalElements ?? page.page?.totalElements ?? 0;
  }

  private getTotalPages(page: PageResponse<any>): number {
    return page.totalPages ?? page.page?.totalPages ?? 0;
  }
}
