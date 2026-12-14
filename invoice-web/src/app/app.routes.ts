import { Routes } from '@angular/router';
import { InvoiceListComponent } from './invoice-list.component';
import { InvoiceDetailComponent } from './invoice-detail.component';

export const routes: Routes = [
  { path: '', component: InvoiceListComponent },
  { path: 'invoices/new', component: InvoiceDetailComponent },
  { path: 'invoices/:id', component: InvoiceDetailComponent },
  { path: '**', redirectTo: '' }
];
