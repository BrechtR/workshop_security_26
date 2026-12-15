package be.splynter.craftcode.invoice.invoice;

import be.splynter.craftcode.invoice.audit.AuditService;
import be.splynter.craftcode.invoice.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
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
	private final AuditService audit;

	public InvoiceController(InvoiceRepository invoices, ReminderService reminders, CurrentUser currentUser,
			AuditService audit) {
		this.invoices = invoices;
		this.reminders = reminders;
		this.currentUser = currentUser;
		this.audit = audit;
	}

	/** The overview in the Angular app: only the invoices of my own organisation. */
	@GetMapping
	public List<Invoice> list() {
		return invoices.findByOrgIdOrderByNumber(currentUser.org());
	}

	@GetMapping("/{id}")
	public Invoice get(@PathVariable Long id) {
		return findOwnInvoice(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	public Invoice create(@RequestBody Invoice invoice) {
		invoice.setId(null);
		invoice.setOrgId(currentUser.org());
		invoice.setCreatedBy(currentUser.username());
		invoice.setStatus(InvoiceStatus.DRAFT);
		Invoice saved = invoices.save(invoice);
		audit.record("INVOICE_CREATED", saved.getId());
		return saved;
	}

	@PutMapping("/{id}")
	@Transactional
	public Invoice update(@PathVariable Long id, @RequestBody Invoice invoice) {
		Invoice existing = findOwnInvoice(id);
		invoice.setId(existing.getId());
		invoice.setOrgId(existing.getOrgId());
		Invoice saved = invoices.save(invoice);
		audit.record("INVOICE_UPDATED", saved.getId());
		return saved;
	}

	@PostMapping("/{id}/send")
	@Transactional
	public Invoice send(@PathVariable Long id) {
		Invoice invoice = findOwnInvoice(id);
		invoice.setStatus(InvoiceStatus.SENT);
		Invoice saved = invoices.save(invoice);
		audit.record("INVOICE_SENT", saved.getId());
		return saved;
	}

	/** Text of the payment reminder e-mail, shown in the app before it is sent. */
	@GetMapping("/{id}/reminder")
	public Map<String, String> reminder(@PathVariable Long id) {
		return Map.of("text", reminders.render(findOwnInvoice(id)));
	}

	/**
	 * Ownership in the query: an invoice of another organisation is "not found".
	 * 404, not 403, so the caller does not learn that the invoice exists.
	 */
	private Invoice findOwnInvoice(Long id) {
		return invoices.findByIdAndOrgId(id, currentUser.org())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
	}
}
