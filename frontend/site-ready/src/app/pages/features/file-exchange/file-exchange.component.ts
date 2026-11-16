import {Component, computed, HostListener, OnInit, signal} from '@angular/core';
import {DatePipe} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {HttpEventType} from '@angular/common/http';
import {Subscription} from 'rxjs';
import {CompanyResponse, ExchangeFile, ExchangeFileList} from '../../../models/api.models';
import {FileExchangeService} from '../../../services/file-exchange.service';
import {CompanyService} from '../../../services/company.service';
import {AuthService} from '../../../services/auth/auth.service';

interface QueueItem {
  file: File;
  loaded: number;
  status: 'pending' | 'uploading' | 'done' | 'error' | 'cancelled';
  error?: string;
}

/** File Exchange: vendors share non-document-controlled files with the operator. Separate from SSV reports. */
@Component({
  selector: 'app-file-exchange',
  imports: [FormsModule, DatePipe],
  templateUrl: './file-exchange.component.html',
})
export class FileExchangeComponent implements OnInit {
  data = signal<ExchangeFileList | null>(null);
  maxGb = computed(() => this.data()?.maxFileSizeGb ?? 5);
  loading = signal(true);
  error = signal('');
  vendors = signal<CompanyResponse[]>([]);
  companyFilter = '';

  queue = signal<QueueItem[]>([]);
  note = '';
  evictionConfirmed = false;
  private current?: Subscription;

  isVendor = computed(() => {
    const r = this.auth.role();
    return r === 'VENDOR' || r === 'VENDOR_MANAGER';
  });
  uploading = computed(() => this.queue().some(q => q.status === 'uploading'));
  pending = computed(() => this.queue().filter(q => q.status === 'pending'));

  /** Oldest files that will be removed to stay within the limit once the pending files are uploaded. */
  evictions = computed<ExchangeFile[]>(() => {
    const d = this.data();
    if (!d || !this.isVendor()) return [];
    const over = d.files.length + this.pending().length - d.maxFiles;
    return over > 0 ? d.files.slice(-over).reverse() : []; // list is newest-first
  });

  constructor(private service: FileExchangeService,
              private companyService: CompanyService,
              private auth: AuthService) {}

  ngOnInit(): void {
    if (!this.isVendor()) {
      this.companyService.listVendors().subscribe(v => this.vendors.set(v));
    }
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.service.list(this.companyFilter || undefined).subscribe({
      next: d => { this.data.set(d); this.loading.set(false); },
      error: e => { this.error.set(this.msg(e)); this.loading.set(false); },
    });
  }

  onSelect(event: Event): void {
    const input = event.target as HTMLInputElement;
    const picked = Array.from(input.files ?? []);
    input.value = '';
    const maxBytes = this.maxGb() * 1024 ** 3;
    const tooBig = picked.filter(f => f.size > maxBytes || f.size === 0);
    this.error.set(tooBig.length
      ? `Skipped ${tooBig.map(f => f.name).join(', ')}: files must be between 1 byte and ${this.maxGb()} GB.` : '');
    const ok = picked.filter(f => !tooBig.includes(f)).map(file => ({file, loaded: 0, status: 'pending' as const}));
    this.queue.update(q => [...q.filter(i => i.status === 'pending' || i.status === 'uploading'), ...ok]);
    this.evictionConfirmed = false;
  }

  removePending(item: QueueItem): void {
    this.queue.update(q => q.filter(i => i !== item));
  }

  start(): void {
    if (this.evictions().length && !this.evictionConfirmed) return;
    this.next();
  }

  private next(): void {
    const item = this.queue().find(q => q.status === 'pending');
    if (!item) {
      this.note = '';
      this.load();
      return;
    }
    this.patch(item, {status: 'uploading'});
    this.current = this.service.upload(item.file, this.note).subscribe({
      next: ev => {
        if (ev.type === HttpEventType.UploadProgress) this.patch(item, {loaded: ev.loaded});
        if (ev.type === HttpEventType.Response) {
          this.patch(item, {status: 'done', loaded: item.file.size});
          this.next();
        }
      },
      error: e => {
        this.patch(item, {status: 'error', error: this.msg(e)});
        this.next();
      },
    });
  }

  cancel(item: QueueItem): void {
    this.current?.unsubscribe(); // aborts the XHR; server discards the partial object
    this.patch(item, {status: 'cancelled'});
    this.next();
  }

  clearFinished(): void {
    this.queue.update(q => q.filter(i => i.status === 'pending' || i.status === 'uploading'));
  }

  download(f: ExchangeFile): void {
    this.service.download(f.id).subscribe({error: e => this.error.set(this.msg(e))});
  }

  remove(f: ExchangeFile): void {
    if (!window.confirm(`Delete "${f.fileName}"? This cannot be undone.`)) return;
    this.service.delete(f.id).subscribe({
      next: () => this.load(),
      error: e => this.error.set(this.msg(e)),
    });
  }

  percent(item: QueueItem): number {
    return item.file.size ? Math.floor(item.loaded / item.file.size * 100) : 0;
  }

  daysLeft(f: ExchangeFile): number {
    return Math.max(0, Math.ceil((new Date(f.expiresAt).getTime() - Date.now()) / 86_400_000));
  }

  size(bytes: number): string {
    if (bytes >= 1024 ** 3) return (bytes / 1024 ** 3).toFixed(2) + ' GB';
    if (bytes >= 1024 ** 2) return (bytes / 1024 ** 2).toFixed(1) + ' MB';
    if (bytes >= 1024) return (bytes / 1024).toFixed(0) + ' KB';
    return bytes + ' B';
  }

  @HostListener('window:beforeunload', ['$event'])
  warnOnLeave(e: BeforeUnloadEvent): void {
    if (this.uploading()) e.preventDefault();
  }

  private patch(item: QueueItem, changes: Partial<QueueItem>): void {
    Object.assign(item, changes);
    this.queue.update(q => [...q]);
  }

  private msg(e: any): string {
    if (e?.status === 413) return `File is too large (max ${this.maxGb()} GB).`;
    return e?.error?.detail || e?.message || 'Request failed';
  }
}
