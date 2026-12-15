package be.splynter.craftcode.invoice.notification;

import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.stereotype.Controller;

import java.security.Principal;

/** Colleagues comment on an invoice, live: "customer called, pays on Friday". */
@Controller
public class CommentController {

	private static final Logger log = LoggerFactory.getLogger(CommentController.class);

	private final InvoiceRepository invoices;
	private final NotificationService notifications;

	public CommentController(InvoiceRepository invoices, NotificationService notifications) {
		this.invoices = invoices;
		this.notifications = notifications;
	}

	/**
	 * Authenticated at CONNECT is not authorized for this message: every SEND is checked again.
	 * Ownership in the query, like the REST API: an invoice of another organisation is not found.
	 */
	@MessageMapping("/invoices.comment")
	public void comment(CommentMessage message, Principal user) {
		String username = StompCaller.username(user);
		String org = StompCaller.org(user);
		invoices.findByIdAndOrgId(message.invoiceId(), org).ifPresentOrElse(
				invoice -> notifications.comment(invoice, username, message.text()),
				() -> log.warn("COMMENT denied: user={} org={} invoiceId={}", username, org, message.invoiceId()));
	}

	public record CommentMessage(Long invoiceId, String author, String text) {
	}
}
