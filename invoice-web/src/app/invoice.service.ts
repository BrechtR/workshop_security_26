import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface Invoice {
  id?: number;
  orgId?: string;
  number: string;
  customerName: string;
  customerEmail?: string;
  amount: number;
  status?: 'DRAFT' | 'SENT' | 'PAID';
  dueDate?: string;
  notes?: string;
  createdBy?: string;
}

@Injectable({ providedIn: 'root' })
export class InvoiceService {
  private http = inject(HttpClient);

  list(): Observable<Invoice[]> { return this.http.get<Invoice[]>('/api/invoices'); }
  get(id: number): Observable<Invoice> { return this.http.get<Invoice>(`/api/invoices/${id}`); }
  create(invoice: Invoice): Observable<Invoice> { return this.http.post<Invoice>('/api/invoices', invoice); }
  update(id: number, invoice: Invoice): Observable<Invoice> { return this.http.put<Invoice>(`/api/invoices/${id}`, invoice); }
  send(id: number): Observable<Invoice> { return this.http.post<Invoice>(`/api/invoices/${id}/send`, {}); }
  reminder(id: number): Observable<{ text: string }> { return this.http.get<{ text: string }>(`/api/invoices/${id}/reminder`); }
}
