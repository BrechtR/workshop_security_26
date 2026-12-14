import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { Invoice, InvoiceService } from './invoice.service';

@Component({
  selector: 'app-invoice-detail',
  imports: [FormsModule],
  template: `
    <h1>{{ id ? 'Invoice ' + invoice().number : 'New invoice' }}</h1>
    @if (invoice().status) { <p>Status: <span class="status {{ invoice().status }}">{{ invoice().status }}</span></p> }
    @if (error()) { <p class="error">{{ error() }}</p> }
    <form (ngSubmit)="save()">
      <label for="number">Number</label>
      <input id="number" name="number" [(ngModel)]="invoice().number" required>
      <label for="customerName">Customer</label>
      <input id="customerName" name="customerName" [(ngModel)]="invoice().customerName" required>
      <label for="customerEmail">Customer e-mail</label>
      <input id="customerEmail" name="customerEmail" type="email" [(ngModel)]="invoice().customerEmail">
      <label for="amount">Amount (EUR)</label>
      <input id="amount" name="amount" type="number" step="0.01" [(ngModel)]="invoice().amount" required>
      <label for="dueDate">Due date</label>
      <input id="dueDate" name="dueDate" type="date" [(ngModel)]="invoice().dueDate">
      <label for="notes">Notes (shown in the reminder)</label>
      <textarea id="notes" name="notes" rows="3" [(ngModel)]="invoice().notes"></textarea>
      <div class="actions">
        <button type="submit">Save</button>
        @if (id && invoice().status === 'DRAFT') { <button type="button" (click)="send()">Send</button> }
        @if (id) { <button type="button" class="secondary" (click)="showReminder()">Preview reminder</button> }
        <button type="button" class="secondary" (click)="back()">Back</button>
      </div>
    </form>
    @if (reminder()) { <h2>Reminder</h2><pre>{{ reminder() }}</pre> }
  `
})
export class InvoiceDetailComponent {
  private service = inject(InvoiceService);
  private router = inject(Router);
  id = Number(inject(ActivatedRoute).snapshot.paramMap.get('id')) || undefined;
  // A signal, so the zoneless change detection re-renders when the invoice arrives.
  invoice = signal<Invoice>({ number: '', customerName: '', amount: 0 });
  reminder = signal('');
  error = signal('');

  constructor() {
    if (this.id) {
      this.service.get(this.id).subscribe({
        next: i => { this.invoice.set(i); this.error.set(''); },
        error: e => this.error.set(`Could not load invoice (${e.status})`)
      });
    }
  }

  save(): void {
    const call = this.id ? this.service.update(this.id, this.invoice()) : this.service.create(this.invoice());
    call.subscribe({ next: () => this.back(), error: e => this.error.set(`Save failed (${e.status})`) });
  }

  send(): void {
    this.service.send(this.id!).subscribe({
      next: i => { this.invoice.set(i); this.error.set(''); },
      error: e => this.error.set(`Send failed (${e.status})`)
    });
  }

  showReminder(): void {
    this.service.reminder(this.id!).subscribe({
      next: r => this.reminder.set(r.text),
      error: e => this.error.set(`Failed (${e.status})`)
    });
  }

  back(): void { this.router.navigate(['/']); }
}
