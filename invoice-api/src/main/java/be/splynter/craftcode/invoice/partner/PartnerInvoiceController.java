package be.splynter.craftcode.invoice.partner;

import be.splynter.craftcode.invoice.audit.AuditService;
import be.splynter.craftcode.invoice.invoice.Invoice;
import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import be.splynter.craftcode.invoice.invoice.InvoiceRequest;
import be.splynter.craftcode.invoice.invoice.InvoiceResponse;
import be.splynter.craftcode.invoice.invoice.InvoiceStatus;
import be.splynter.craftcode.invoice.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
@PreAuthorize("hasRole('PARTNER')")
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
	public List<InvoiceResponse> list() {
		return invoices.findByOrgIdOrderByNumber(currentUser.org()).stream().map(InvoiceResponse::of).toList();
	}

	@GetMapping("/{id}")
	public InvoiceResponse get(@PathVariable Long id) {
		return invoices.findByIdAndOrgId(id, currentUser.org())
				.map(InvoiceResponse::of)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
	}

	/** The ERP pushes a new invoice. */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public InvoiceResponse create(@Valid @RequestBody InvoiceRequest request) {
		Invoice invoice = new Invoice();
		request.applyTo(invoice);
		invoice.setOrgId(currentUser.org());
		invoice.setCreatedBy(currentUser.username());
		invoice.setStatus(InvoiceStatus.DRAFT);
		Invoice saved = invoices.save(invoice);
		audit.record("INVOICE_CREATED", saved.getId());
		return InvoiceResponse.of(saved);
	}
}
