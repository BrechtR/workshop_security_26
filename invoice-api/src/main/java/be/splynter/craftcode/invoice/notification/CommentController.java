package be.splynter.craftcode.invoice.notification;

import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.support.MethodArgumentNotValidException;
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
	public void comment(@Valid CommentRequest request, Principal user) {
		String username = StompCaller.username(user);
		String org = StompCaller.org(user);
		invoices.findByIdAndOrgId(request.invoiceId(), org).ifPresentOrElse(
				invoice -> notifications.comment(invoice, username, request.text()),
				() -> log.warn("COMMENT denied: user={} org={} invoiceId={}", username, org, request.invoiceId()));
	}

	/** An invalid message is dropped with one log line, not a stack trace per message. */
	@MessageExceptionHandler({MethodArgumentNotValidException.class, MessageConversionException.class})
	public void invalidMessage(Exception e, Principal user) {
		log.warn("COMMENT rejected, invalid message: user={} reason={}", StompCaller.username(user), e.getClass().getSimpleName());
	}

	/**
	 * What a client may send: the schema of a comment. No author: that is the caller from the token.
	 * An unknown field such as "author" is refused (spring.jackson.deserialization.fail-on-unknown-properties).
	 */
	public record CommentRequest(@NotNull Long invoiceId, @NotBlank @Size(max = 500) String text) {
	}
}
