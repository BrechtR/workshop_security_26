package be.splynter.craftcode.invoice.notification;

import be.splynter.craftcode.invoice.invoice.Invoice;
import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Controller;

import java.security.Principal;

/** Colleagues comment on an invoice, live: "customer called, pays on Friday". */
@Controller
public class CommentController {

	private final InvoiceRepository invoices;
	private final NotificationService notifications;

	public CommentController(InvoiceRepository invoices, NotificationService notifications) {
		this.invoices = invoices;
		this.notifications = notifications;
	}

	/**
	 * Every message is checked on its own: a valid CONNECT an hour ago says nothing about this invoice.
	 * Who wrote it comes from the token, the invoice must belong to the caller's organisation.
	 */
	@MessageMapping("/invoices.comment")
	public void comment(@Valid @Payload CommentRequest request, Principal principal) {
		Jwt caller = ((JwtAuthenticationToken) principal).getToken();
		Invoice invoice = invoices.findByIdAndOrgId(request.invoiceId(), caller.getClaimAsString("org"))
				.orElseThrow(() -> new AccessDeniedException("Not your organisation's invoice"));
		notifications.comment(invoice, caller.getClaimAsString("preferred_username"), request.text());
	}

	/** Only what the client may send: no author, that comes from the token. */
	public record CommentRequest(@NotNull Long invoiceId, @NotBlank @Size(max = 500) String text) {
	}
}
