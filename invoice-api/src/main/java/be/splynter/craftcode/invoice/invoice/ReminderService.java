package be.splynter.craftcode.invoice.invoice;

import org.springframework.stereotype.Service;

@Service
public class ReminderService {

	private static final String TEMPLATE = """
			Dear %s,

			Our invoice %s of EUR %s was due on %s.
			%s

			Kind regards,
			The invoicing team""";

	public String render(Invoice invoice) {
		// Fixed template, user input only as arguments: nothing in the input is ever evaluated.
		return TEMPLATE.formatted(
				invoice.getCustomerName(),
				invoice.getNumber(),
				invoice.getAmount().toPlainString(),
				invoice.getDueDate(),
				invoice.getNotes() == null ? "" : invoice.getNotes());
	}
}
