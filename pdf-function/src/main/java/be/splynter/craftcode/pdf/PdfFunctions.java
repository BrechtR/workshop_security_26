package be.splynter.craftcode.pdf;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The serverless function. The platform (AWS Lambda with an SQS trigger; locally LocalQueueTrigger)
 * calls it with the body of one queue message and stores the result in blob storage.
 */
@Configuration
public class PdfFunctions {

	private static final Logger log = LoggerFactory.getLogger(PdfFunctions.class);

	@Bean
	public Function<String, PdfDocument> renderInvoicePdf(InvoicePdfRenderer renderer, JsonMapper json, Validator validator) {
		return message -> {
			// Distrust the event: the schema is checked before anything is used.
			PdfJob job = json.readValue(message, PdfJob.class);
			Set<ConstraintViolation<PdfJob>> violations = validator.validate(job);
			if (!violations.isEmpty()) {
				String fields = violations.stream().map(v -> v.getPropertyPath().toString()).sorted()
						.collect(Collectors.joining(", "));
				log.warn("PDF job rejected: invalid fields [{}]", fields);
				throw new IllegalArgumentException("Invalid PDF job: " + fields);
			}
			log.info("PDF job: invoice={} org={} requestedBy={}", job.number(), job.orgId(), job.requestedBy());
			return new PdfDocument("pdfs/" + job.orgId() + "/" + job.number() + ".pdf", renderer.render(job));
		};
	}
}
