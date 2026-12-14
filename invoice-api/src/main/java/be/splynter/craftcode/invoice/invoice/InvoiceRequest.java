package be.splynter.craftcode.invoice.invoice;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Only what a client may set. No id, orgId, status or createdBy:
 * those come from the URL, the token or our own business logic.
 */
public record InvoiceRequest(
		// Letters, digits and hyphens: the number ends up in file names and e-mails later (allowlist, not blocklist).
		@NotBlank @Pattern(regexp = "[A-Za-z0-9-]{1,30}") String number,
		@NotBlank @Size(max = 200) String customerName,
		@Email @Size(max = 200) String customerEmail,
		@NotNull @Positive BigDecimal amount,
		LocalDate dueDate,
		@Size(max = 1000) String notes) {

	public void applyTo(Invoice invoice) {
		invoice.setNumber(number);
		invoice.setCustomerName(customerName);
		invoice.setCustomerEmail(customerEmail);
		invoice.setAmount(amount);
		invoice.setDueDate(dueDate);
		invoice.setNotes(notes);
	}
}
