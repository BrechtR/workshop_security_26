package be.splynter.craftcode.invoice.admin;

import be.splynter.craftcode.invoice.audit.AuditEntry;
import be.splynter.craftcode.invoice.audit.AuditRepository;
import be.splynter.craftcode.invoice.invoice.Invoice;
import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Support tooling for our own administrators. Not linked from the Angular app,
 * so "nobody knows it is there".
 */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

	private final InvoiceRepository invoices;
	private final AuditRepository audit;

	public AdminController(InvoiceRepository invoices, AuditRepository audit) {
		this.invoices = invoices;
		this.audit = audit;
	}

	/** Export of all invoices of all organisations, for the yearly report. */
	@GetMapping("/invoices/export")
	public List<Invoice> exportAll() {
		return invoices.findAll();
	}

	@GetMapping("/audit")
	public List<AuditEntry> auditTrail() {
		return audit.findAll();
	}
}
