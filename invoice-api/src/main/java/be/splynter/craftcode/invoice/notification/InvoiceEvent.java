package be.splynter.craftcode.invoice.notification;

/** What the subscribers of /topic/org.{org}.invoices receive. */
public record InvoiceEvent(String type, Long invoiceId, String number, String by, String text) {
}
