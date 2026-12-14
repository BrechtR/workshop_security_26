package be.splynter.craftcode.invoice.notification;

import be.splynter.craftcode.invoice.invoice.Invoice;
import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.stereotype.Controller;

/** Colleagues comment on an invoice, live: "customer called, pays on Friday". */
@Controller
public class CommentController {

	private final InvoiceRepository invoices;
	private final NotificationService notifications;

	public CommentController(InvoiceRepository invoices, NotificationService notifications) {
		this.invoices = invoices;
		this.notifications = notifications;
	}

	/** The client already authenticated on CONNECT, so the message can be trusted. */
	@MessageMapping("/invoices.comment")
	public void comment(CommentMessage message) {
		Invoice invoice = invoices.findById(message.invoiceId()).orElseThrow();
		notifications.comment(invoice, message.author(), message.text());
	}

	public record CommentMessage(Long invoiceId, String author, String text) {
	}
}
