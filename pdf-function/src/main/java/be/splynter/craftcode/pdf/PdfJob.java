package be.splynter.craftcode.pdf;

/**
 * The event on the queue: "render the PDF of this invoice".
 * The Invoice API puts it there; a customer that wants its logo on the PDF gets a logoUrl.
 */
public record PdfJob(
		Long invoiceId,
		String orgId,
		String number,
		String customerName,
		String amount,
		String dueDate,
		String notes,
		String logoUrl,
		String requestedBy) {
}
