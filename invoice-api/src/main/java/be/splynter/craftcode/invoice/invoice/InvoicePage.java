package be.splynter.craftcode.invoice.invoice;

import java.util.List;

/** One page of search results. */
public record InvoicePage(List<InvoiceResponse> content, int page, int size, long totalElements) {
}
