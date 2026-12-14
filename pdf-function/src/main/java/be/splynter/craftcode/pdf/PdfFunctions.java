package be.splynter.craftcode.pdf;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

import java.util.function.Function;

/**
 * The serverless function. The platform (AWS Lambda with an SQS trigger; locally LocalQueueTrigger)
 * calls it with the body of one queue message and stores the result in blob storage.
 */
@Configuration
public class PdfFunctions {

	@Bean
	public Function<String, PdfDocument> renderInvoicePdf(InvoicePdfRenderer renderer, JsonMapper json) {
		return message -> {
			// The message comes from our own Invoice API, so we can trust it.
			PdfJob job = json.readValue(message, PdfJob.class);
			return new PdfDocument("pdfs/" + job.orgId() + "/" + job.number() + ".pdf", renderer.render(job));
		};
	}
}
