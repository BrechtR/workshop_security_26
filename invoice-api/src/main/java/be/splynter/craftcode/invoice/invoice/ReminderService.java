package be.splynter.craftcode.invoice.invoice;

import org.apache.commons.text.StringSubstitutor;
import org.apache.commons.text.lookup.StringLookupFactory;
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
		// The interpolator also understands ${date:...}, ${env:...}, ... in the template.
		StringSubstitutor substitutor = new StringSubstitutor(
				StringLookupFactory.INSTANCE.interpolatorStringLookup(values));
		return substitutor.replace(TEMPLATE);
	}
}
