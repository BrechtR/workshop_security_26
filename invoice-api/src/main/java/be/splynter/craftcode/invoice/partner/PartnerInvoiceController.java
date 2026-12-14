package be.splynter.craftcode.invoice.partner;

import be.splynter.craftcode.invoice.audit.AuditService;
import be.splynter.craftcode.invoice.invoice.Invoice;
import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import be.splynter.craftcode.invoice.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Step 1: the public API for the ERP systems of our customers.
 * Partners call it over the internet, through the API gateway, with a client credentials token.
 */
@RestController
@RequestMapping("/api/partner/invoices")
public class PartnerInvoiceController {

	private final InvoiceRepository invoices;
	private final CurrentUser currentUser;
	private final AuditService audit;

	public PartnerInvoiceController(InvoiceRepository invoices, CurrentUser currentUser, AuditService audit) {
		this.invoices = invoices;
		this.currentUser = currentUser;
		this.audit = audit;
	}

	@GetMapping
	public List<Invoice> list() {
		return invoices.findByOrgIdOrderByNumber(currentUser.org());
	}

	@GetMapping("/{id}")
	public Invoice get(@PathVariable Long id) {
		return invoices.findById(id)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
	}

	/** The ERP pushes a new invoice. */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public Invoice create(@RequestBody Invoice invoice) {
		invoice.setOrgId(currentUser.org());
		invoice.setCreatedBy(currentUser.username());
		Invoice saved = invoices.save(invoice);
		audit.record("INVOICE_CREATED", saved.getId());
		return saved;
	}
}
