package be.splynter.craftcode.invoice.invoice;

import be.splynter.craftcode.invoice.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/invoices")
public class InvoiceController {

	private final InvoiceRepository invoices;
	private final ReminderService reminders;
	private final CurrentUser currentUser;

	public InvoiceController(InvoiceRepository invoices, ReminderService reminders, CurrentUser currentUser) {
		this.invoices = invoices;
		this.reminders = reminders;
		this.currentUser = currentUser;
	}

	/** The overview in the Angular app: only the invoices of my own organisation. */
	@GetMapping
	public List<Invoice> list() {
		return invoices.findByOrgIdOrderByNumber(currentUser.org());
	}

	@GetMapping("/{id}")
	public Invoice get(@PathVariable Long id) {
		return invoices.findById(id)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public Invoice create(@RequestBody Invoice invoice) {
		invoice.setId(null);
		invoice.setOrgId(currentUser.org());
		invoice.setCreatedBy(currentUser.username());
		invoice.setStatus(InvoiceStatus.DRAFT);
		return invoices.save(invoice);
	}

	@PutMapping("/{id}")
	public Invoice update(@PathVariable Long id, @RequestBody Invoice invoice) {
		if (!invoices.existsById(id)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		invoice.setId(id);
		return invoices.save(invoice);
	}

	@PostMapping("/{id}/send")
	public Invoice send(@PathVariable Long id) {
		Invoice invoice = get(id);
		invoice.setStatus(InvoiceStatus.SENT);
		return invoices.save(invoice);
	}

	/** Text of the payment reminder e-mail, shown in the app before it is sent. */
	@GetMapping("/{id}/reminder")
	public Map<String, String> reminder(@PathVariable Long id) {
		return Map.of("text", reminders.render(get(id)));
	}
}
