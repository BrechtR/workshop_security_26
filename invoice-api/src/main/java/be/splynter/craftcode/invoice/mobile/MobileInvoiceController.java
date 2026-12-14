package be.splynter.craftcode.invoice.mobile;

import be.splynter.craftcode.invoice.audit.AuditService;
import be.splynter.craftcode.invoice.invoice.Invoice;
import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import be.splynter.craftcode.invoice.invoice.InvoiceResponse;
import be.splynter.craftcode.invoice.invoice.InvoiceStatus;
import be.splynter.craftcode.invoice.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Step 2: the API for the mobile app. The app calls it through the API gateway,
 * with a token of the Keycloak client "invoice-mobile".
 */
@RestController
@RequestMapping("/api/mobile/invoices")
@PreAuthorize("hasRole('EMPLOYEE')")
public class MobileInvoiceController {

	private final InvoiceRepository invoices;
	private final CurrentUser currentUser;
	private final AuditService audit;

	public MobileInvoiceController(InvoiceRepository invoices, CurrentUser currentUser, AuditService audit) {
		this.invoices = invoices;
		this.currentUser = currentUser;
		this.audit = audit;
	}

	/** The list on the phone: the open invoices of my organisation. */
	@GetMapping
	public List<InvoiceResponse> open() {
		return invoices.findByOrgIdOrderByNumber(currentUser.org()).stream()
				.filter(i -> i.getStatus() != InvoiceStatus.PAID)
				.map(InvoiceResponse::of)
				.toList();
	}

	/**
	 * Mark an invoice as paid, from the phone. Only administrators may do this.
	 * The app stores the role of the user after login, hides the button for everybody else
	 * and sends the role along in a header.
	 */
	@PostMapping("/{id}/mark-paid")
	public InvoiceResponse markPaid(@PathVariable Long id,
			@RequestHeader(name = "X-App-Role", required = false) String appRole) {
		if (!"admin".equals(appRole)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN);
		}
		Invoice invoice = invoices.findByIdAndOrgId(id, currentUser.org())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
		invoice.setStatus(InvoiceStatus.PAID);
		Invoice saved = invoices.save(invoice);
		audit.record("INVOICE_PAID", id);
		return InvoiceResponse.of(saved);
	}
}
