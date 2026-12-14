import { Component, inject, signal } from '@angular/core';
import { CurrencyPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { Invoice, InvoiceService } from './invoice.service';

@Component({
  selector: 'app-invoice-list',
  imports: [RouterLink, CurrencyPipe],
  template: `
    <h1>Invoices</h1>
    <p><a routerLink="/invoices/new"><button>New invoice</button></a></p>
    @if (error()) { <p class="error">{{ error() }}</p> }
    <table>
      <thead><tr><th>Number</th><th>Customer</th><th>Amount</th><th>Due</th><th>Status</th></tr></thead>
      <tbody>
        @for (invoice of invoices(); track invoice.id) {
          <tr>
            <td><a [routerLink]="['/invoices', invoice.id]">{{ invoice.number }}</a></td>
            <td>{{ invoice.customerName }}</td>
            <td>{{ invoice.amount | currency:'EUR' }}</td>
            <td>{{ invoice.dueDate }}</td>
            <td><span class="status {{ invoice.status }}">{{ invoice.status }}</span></td>
          </tr>
        }
      </tbody>
    </table>
  `
})
export class InvoiceListComponent {
  private service = inject(InvoiceService);
  invoices = signal<Invoice[]>([]);
  error = signal('');

  constructor() {
    this.service.list().subscribe({
      next: list => this.invoices.set(list),
      error: e => this.error.set(`Could not load invoices (${e.status})`)
    });
  }
}
