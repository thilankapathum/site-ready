import {Component, computed, OnInit, signal} from '@angular/core';
import {CompanyResponse, EngineerStatsResponse} from '../../../models/api.models';
import {ManagerService} from '../../../services/manager.service';
import {ActivatedRoute, Router, RouterLink} from '@angular/router';
import {AuthService} from '../../../services/auth/auth.service';
import {CompanyService} from '../../../services/company.service';
import {FormsModule} from '@angular/forms';

@Component({
  selector: 'app-manager-dashboard',
  imports: [
    RouterLink,
    FormsModule,
  ],
  templateUrl: './manager-dashboard.component.html',
  styleUrl: './manager-dashboard.component.css'
})
export class ManagerDashboardComponent implements OnInit {
  user = this.auth.currentUser;

  stats   = signal<EngineerStatsResponse[]>([]);
  loading = signal(true);

  vendors       = signal<CompanyResponse[]>([]);
  projects      = signal<string[]>([]);
  vendorFilter  = '';
  projectFilter = signal('');
  projectQuery  = signal('');

  filteredProjects = computed(() => {
    const q = this.projectQuery().trim().toLowerCase();
    return q ? this.projects().filter(p => p.toLowerCase().includes(q)) : this.projects();
  });

  summaryStats = computed(() => {
    const s = this.stats();
    const total   = s.reduce((a, e) => a + e.totalReports, 0);
    const pending = s.reduce((a, e) => a + e.pendingReview, 0);
    const approved = s.reduce((a, e) => a + e.totalApproved, 0);
    const condApproved = s.reduce((a, e) => a + e.conditionallyApproved, 0);
    const resub   = s.reduce((a, e) => a + e.resubmissionRequired, 0);
    return [
      { label: 'Total Reports',   value: total,   color: 'text-base-content', sub: `${s.length} engineers`, status: '' },
      { label: 'Pending Review',  value: pending,  color: 'text-info',         sub: null, status: 'PENDING_REVIEW' },
      { label: 'Resubmission',    value: resub,    color: 'text-warning',      sub: null, status: 'RESUBMISSION_REQUIRED' },
      { label: 'Approved',        value: approved, color: 'text-success',      sub: `Including ${condApproved} Conditionally Approved`, status: 'APPROVED,CONDITIONALLY_APPROVED' },
    ];
  });

  teamTotal   = computed(() => this.stats().reduce((a, e) => a + e.totalReports, 0));
  teamPending = computed(() => this.stats().reduce((a, e) => a + e.pendingReview, 0));
  teamApproved = computed(() => this.stats().reduce((a, e) => a + e.totalApproved, 0));

  constructor(private managerService: ManagerService, private auth: AuthService,
              private companyService: CompanyService, private router: Router,
              private route: ActivatedRoute) {}

  // Same param names as Search; kept in the URL so the filters survive Back navigation
  private filterParams() {
    return {
      ...(this.vendorFilter && {vendorCompanyId: this.vendorFilter}),
      ...(this.projectFilter() && {project: this.projectFilter()}),
    };
  }

  private syncUrl(): void {
    this.router.navigate([], {relativeTo: this.route, queryParams: this.filterParams(), replaceUrl: true});
  }

  // Drill down to Search, carrying the table's current vendor/project filters
  openSearch(e: EngineerStatsResponse, status = '', ev?: Event): void {
    ev?.stopPropagation();
    this.router.navigate(['/search'], {
      queryParams: {
        engineerId: e.engineerId,
        ...this.filterParams(),
        ...(status && {status}),
      }
    });
  }

  // Summary card drill-down: every team engineer (the cards sum them) + the current vendor/project filters
  openCardSearch(status: string): void {
    const ids = this.stats().map(e => e.engineerId);
    if (!ids.length) return; // no team: an empty engineer filter would mean "all engineers"
    this.router.navigate(['/search'], {
      queryParams: {engineerId: ids.join(','), ...this.filterParams(), ...(status && {status})}
    });
  }

  openReport(id: string, ev: Event): void {
    ev.stopPropagation();
    this.router.navigate(['/reports', id]);
  }

  ngOnInit(): void {
    const q = this.route.snapshot.queryParamMap;
    this.vendorFilter = q.get('vendorCompanyId') ?? '';
    this.projectFilter.set(q.get('project') ?? '');
    this.companyService.listVendors().subscribe(v => this.vendors.set(v));
    this.loadProjects();
    this.loadStats();
  }

  onVendorChange(): void {
    this.projectFilter.set('');
    this.syncUrl();
    this.loadProjects();
    this.loadStats();
  }

  selectProject(project: string): void {
    this.projectFilter.set(project);
    this.projectQuery.set('');
    (document.activeElement as HTMLElement | null)?.blur(); // closes the DaisyUI focus dropdown
    this.syncUrl();
    this.loadStats();
  }

  private loadProjects(): void {
    this.managerService.getTeamProjects(this.vendorFilter).subscribe(p => this.projects.set(p));
  }

  private loadStats(): void {
    this.loading.set(true);
    this.managerService.getEngineersStats(this.vendorFilter, this.projectFilter()).subscribe({
      next: s => { this.stats.set(s); this.loading.set(false); },
      error: () => this.loading.set(false),
    });
  }

  formatHours(hours: number): string {
    if (hours < 1) return `${Math.round(hours * 60)}m`;
    if (hours < 24) return `${hours.toFixed(1)}h`;
    return `${(hours / 24).toFixed(1)}d`;
  }

  performanceLabel(e: EngineerStatsResponse): string {
    if (e.totalReports === 0) return '—';
    if (e.longestPendingDays !== null && e.longestPendingDays > 28) return 'bg-error';
    if (e.pendingReview === 0 && e.totalReports > 0) return 'bg-success';
    if (e.avgReviewHours !== null && e.avgReviewHours > 72) return 'bg-warning';
    return 'bg-info';
  }
}
