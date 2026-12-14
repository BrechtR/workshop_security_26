package be.splynter.craftcode.invoice.notification;

import be.splynter.craftcode.invoice.invoice.Invoice;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

/** Pushes invoice events to everybody of the organisation that is connected. */
@Service
public class NotificationService {

	private final SimpMessagingTemplate messaging;

	public NotificationService(SimpMessagingTemplate messaging) {
		this.messaging = messaging;
	}

	public static String topicOf(String org) {
		return "/topic/org." + org + ".invoices";
	}

	public void invoiceSent(Invoice invoice, String by) {
		publish(invoice, new InvoiceEvent("SENT", invoice.getId(), invoice.getNumber(), by, null));
	}

	public void comment(Invoice invoice, String by, String text) {
		publish(invoice, new InvoiceEvent("COMMENT", invoice.getId(), invoice.getNumber(), by, text));
	}

	private void publish(Invoice invoice, InvoiceEvent event) {
		messaging.convertAndSend(topicOf(invoice.getOrgId()), event);
	}
}
