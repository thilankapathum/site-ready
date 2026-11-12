import {Injectable} from '@angular/core';
import {HttpClient, HttpEvent, HttpParams} from '@angular/common/http';
import {map, Observable} from 'rxjs';
import {ExchangeFile, ExchangeFileList} from '../models/api.models';

export const MAX_EXCHANGE_FILE_BYTES = 1024 * 1024 * 1024; // keep in sync with FileExchangeService.MAX_FILE_BYTES

@Injectable({providedIn: 'root'})
export class FileExchangeService {

  private readonly BASE = '/api/file-exchange';

  constructor(private http: HttpClient) {}

  list(companyId?: string): Observable<ExchangeFileList> {
    const params = companyId ? new HttpParams().set('companyId', companyId) : undefined;
    return this.http.get<ExchangeFileList>(this.BASE, {params});
  }

  /** Raw streamed PUT; emits progress events. Unsubscribing aborts the upload. */
  upload(file: File, note: string): Observable<HttpEvent<ExchangeFile>> {
    let params = new HttpParams().set('name', file.name);
    if (note.trim()) params = params.set('note', note.trim());
    return this.http.put<ExchangeFile>(this.BASE, file, {
      params,
      headers: {'Content-Type': 'application/octet-stream'},
      reportProgress: true,
      observe: 'events',
    });
  }

  delete(id: string): Observable<void> {
    return this.http.delete<void>(`${this.BASE}/${id}`);
  }

  /** Hands the download to the browser's own download manager (no 1 GB blob in memory). */
  download(id: string): Observable<void> {
    return this.http.post<{ token: string }>(`${this.BASE}/${id}/download-token`, null).pipe(
      map(({token}) => {
        window.location.href = `${this.BASE}/${id}/download?token=${encodeURIComponent(token)}`;
      }));
  }
}
