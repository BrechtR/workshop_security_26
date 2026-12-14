package be.splynter.craftcode.pdf;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * The event on the queue: "render the PDF of this invoice".
 * The schema is enforced: the function does not trust the queue, whoever put the message there.
 * orgId and number end up in a path, so they may only contain safe characters.
 * No logoUrl any more: the function loads nothing from outside (the logo would be embedded in the function).
 */
public record PdfJob(
		@NotNull @Positive Long invoiceId,
		@NotBlank @Pattern(regexp = "[a-z0-9-]{1,40}") String orgId,
		@NotBlank @Pattern(regexp = "[A-Za-z0-9-]{1,30}") String number,
		@NotBlank @Size(max = 200) String customerName,
		@NotBlank @Pattern(regexp = "\\d{1,10}(\\.\\d{1,2})?") String amount,
		@Size(max = 10) String dueDate,
		@Size(max = 1000) String notes,
		@NotBlank @Size(max = 100) String requestedBy) {
}
