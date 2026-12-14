package be.splynter.craftcode.pdf;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** HTML template in, PDF out. */
@Component
public class InvoicePdfRenderer {

	private static final String TEMPLATE = """
			<html><body style="font-family: sans-serif">
			<h1>Invoice %s</h1>
			<p>Customer: %s</p>
			<p>Amount: EUR %s</p>
			<p>Due date: %s</p>
			<p>%s</p>
			</body></html>
			""";

	public byte[] render(PdfJob job) {
		// Every value from the event is text, never markup.
		String html = TEMPLATE.formatted(escape(job.number()), escape(job.customerName()), escape(job.amount()),
				escape(job.dueDate()), escape(job.notes()));
		try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			PdfRendererBuilder builder = new PdfRendererBuilder();
			builder.useFastMode();
			// No external resources, whatever the template says: no SSRF to the metadata service or the intranet.
			builder.useUriResolver((baseUri, uri) -> null);
			builder.withHtmlContent(html, null);
			builder.toStream(out);
			builder.run();
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String escape(String value) {
		if (value == null) {
			return "";
		}
		return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
				.replace("'", "&#39;");
	}
}
