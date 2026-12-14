import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface Invoice {
  id?: number;
  number: string;
  customerName: string;
  customerEmail?: string;
  amount: number;
  status?: 'DRAFT' | 'SENT' | 'PAID';
  dueDate?: string;
  notes?: string;
}

/** What the API accepts: only the fields a user may set. */
function toRequest(i: Invoice) {
  return { number: i.number, customerName: i.customerName, customerEmail: i.customerEmail,
           amount: i.amount, dueDate: i.dueDate, notes: i.notes };
}

@Injectable({ providedIn: 'root' })
export class InvoiceService {
  private http = inject(HttpClient);

  list(): Observable<Invoice[]> { return this.http.get<Invoice[]>('/api/invoices'); }
  get(id: number): Observable<Invoice> { return this.http.get<Invoice>(`/api/invoices/${id}`); }
  create(invoice: Invoice): Observable<Invoice> { return this.http.post<Invoice>('/api/invoices', toRequest(invoice)); }
  update(id: number, invoice: Invoice): Observable<Invoice> { return this.http.put<Invoice>(`/api/invoices/${id}`, toRequest(invoice)); }
  send(id: number): Observable<Invoice> { return this.http.post<Invoice>(`/api/invoices/${id}/send`, {}); }
  reminder(id: number): Observable<{ text: string }> { return this.http.get<{ text: string }>(`/api/invoices/${id}/reminder`); }
}
