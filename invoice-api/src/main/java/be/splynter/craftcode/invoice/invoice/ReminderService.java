package be.splynter.craftcode.invoice.invoice;

import org.apache.commons.text.StringSubstitutor;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class ReminderService {

	private static final String TEMPLATE = """
			Dear ${customer},

			Our invoice ${number} of EUR ${amount} was due on ${due}.
			${notes}

			Kind regards,
			The invoicing team""";

	public String render(Invoice invoice) {
		Map<String, String> values = Map.of(
				"customer", invoice.getCustomerName(),
				"number", invoice.getNumber(),
				"amount", invoice.getAmount().toPlainString(),
				"due", String.valueOf(invoice.getDueDate()),
				"notes", invoice.getNotes() == null ? "" : invoice.getNotes());
		// Only our own keys, no ${prefix:...} lookups, and the values (user input) are never evaluated.
		StringSubstitutor substitutor = new StringSubstitutor(values);
		substitutor.setDisableSubstitutionInValues(true);
		return substitutor.replace(TEMPLATE);
	}
}
