package be.splynter.craftcode.invoice.invoice;

import be.splynter.craftcode.invoice.audit.AuditService;
import be.splynter.craftcode.invoice.notification.NotificationService;
import be.splynter.craftcode.invoice.pdf.PdfJobQueue;
import be.splynter.craftcode.invoice.security.CurrentUser;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/invoices")
@PreAuthorize("hasRole('EMPLOYEE')")
public class InvoiceController {

	private static final Logger log = LoggerFactory.getLogger(InvoiceController.class);

	private final InvoiceRepository invoices;
	private final ReminderService reminders;
	private final CurrentUser currentUser;
	private final AuditService audit;
	private final NotificationService notifications;
	private final PdfJobQueue pdfJobs;
	private final InvoiceSearch search;

	public InvoiceController(InvoiceRepository invoices, ReminderService reminders, CurrentUser currentUser,
			AuditService audit, NotificationService notifications, PdfJobQueue pdfJobs, InvoiceSearch search) {
		this.invoices = invoices;
		this.reminders = reminders;
		this.currentUser = currentUser;
		this.audit = audit;
		this.notifications = notifications;
		this.pdfJobs = pdfJobs;
		this.search = search;
	}

	/** Step 7: search on customer name, sort on any column, page through the results. */
	@GetMapping("/search")
	public InvoicePage search(@RequestParam(defaultValue = "") String q,
			@RequestParam(defaultValue = "number") String sort,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		List<InvoiceResponse> content = search.search(currentUser.org(), q, sort, page, size).stream()
				.map(InvoiceResponse::of).toList();
		return new InvoicePage(content, page, size, search.count(currentUser.org(), q));
	}

	/** The overview in the Angular app: only the invoices of my own organisation. */
	@GetMapping
	public List<InvoiceResponse> list() {
		return invoices.findByOrgIdOrderByNumber(currentUser.org()).stream().map(InvoiceResponse::of).toList();
	}

	@GetMapping("/{id}")
	public InvoiceResponse get(@PathVariable Long id) {
		return InvoiceResponse.of(owned(id));
	}

	/** Ownership in the query: an invoice of another organisation does not exist for this caller (404). */
	private Invoice owned(Long id) {
		return invoices.findByIdAndOrgId(id, currentUser.org())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
	}

	/** Change and audit row in one transaction: no change without its audit row, no audit row without its change. */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	public InvoiceResponse create(@Valid @RequestBody InvoiceRequest request) {
		Invoice invoice = new Invoice();
		request.applyTo(invoice);
		invoice.setOrgId(currentUser.org());
		invoice.setCreatedBy(currentUser.username());
		invoice.setStatus(InvoiceStatus.DRAFT);
		Invoice saved = invoices.save(invoice);
		audit.record("INVOICE_CREATED", saved.getId());
		log.atInfo().setMessage("Invoice created")
				.addKeyValue("invoice.number", saved.getNumber())
				.addKeyValue("user.name", currentUser.username())
				.log();
		return InvoiceResponse.of(saved);
	}

	@PutMapping("/{id}")
	@Transactional
	public InvoiceResponse update(@PathVariable Long id, @Valid @RequestBody InvoiceRequest request) {
		Invoice invoice = owned(id);
		request.applyTo(invoice);
		Invoice saved = invoices.save(invoice);
		audit.record("INVOICE_UPDATED", id);
		return InvoiceResponse.of(saved);
	}

	@PostMapping("/{id}/send")
	@Transactional
	public InvoiceResponse send(@PathVariable Long id) {
		Invoice invoice = owned(id);
		invoice.setStatus(InvoiceStatus.SENT);
		Invoice saved = invoices.save(invoice);
		audit.record("INVOICE_SENT", id);
		notifications.invoiceSent(saved, currentUser.username());
		return InvoiceResponse.of(saved);
	}

	/** Step 4: the PDF is rendered by a serverless function. We put a job on the queue and answer right away. */
	@PostMapping("/{id}/pdf")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public Map<String, String> pdf(@PathVariable Long id) {
		Invoice invoice = owned(id);
		pdfJobs.enqueue(invoice, currentUser.username());
		return Map.of("status", "queued", "path", "pdfs/" + invoice.getOrgId() + "/" + invoice.getNumber() + ".pdf");
	}

	/** Text of the payment reminder e-mail, shown in the app before it is sent. */
	@GetMapping("/{id}/reminder")
	public Map<String, String> reminder(@PathVariable Long id) {
		return Map.of("text", reminders.render(owned(id)));
	}
}
