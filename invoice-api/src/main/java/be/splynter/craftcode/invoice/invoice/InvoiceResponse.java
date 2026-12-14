package be.splynter.craftcode.invoice.invoice;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Only what a client may see: no orgId, no createdBy. */
public record InvoiceResponse(
		Long id,
		String number,
		String customerName,
		String customerEmail,
		BigDecimal amount,
		InvoiceStatus status,
		LocalDate dueDate,
		String notes) {

	public static InvoiceResponse of(Invoice invoice) {
		return new InvoiceResponse(invoice.getId(), invoice.getNumber(), invoice.getCustomerName(),
				invoice.getCustomerEmail(), invoice.getAmount(), invoice.getStatus(), invoice.getDueDate(),
				invoice.getNotes());
	}
}
