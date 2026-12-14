package be.splynter.craftcode.invoice.pdf;

import be.splynter.craftcode.invoice.invoice.Invoice;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Puts a "render this PDF" event on the queue of the PDF function.
 * In AWS this is an SQS queue; locally it is the Redis list "pdf-jobs".
 */
@Component
public class PdfJobQueue {

	private final StringRedisTemplate redis;
	private final JsonMapper json;

	public PdfJobQueue(StringRedisTemplate redis, JsonMapper json) {
		this.redis = redis;
		this.json = json;
	}

	public void enqueue(Invoice invoice, String requestedBy) {
		Map<String, Object> event = new LinkedHashMap<>();
		event.put("invoiceId", invoice.getId());
		event.put("orgId", invoice.getOrgId());
		event.put("number", invoice.getNumber());
		event.put("customerName", invoice.getCustomerName());
		event.put("amount", invoice.getAmount().toPlainString());
		event.put("dueDate", String.valueOf(invoice.getDueDate()));
		event.put("notes", invoice.getNotes());
		event.put("requestedBy", requestedBy);
		redis.opsForList().leftPush("pdf-jobs", json.writeValueAsString(event));
	}
}
