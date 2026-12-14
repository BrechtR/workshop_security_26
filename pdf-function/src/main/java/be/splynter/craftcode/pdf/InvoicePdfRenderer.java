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
			%s
			<h1>Invoice %s</h1>
			<p>Customer: %s</p>
			<p>Amount: EUR %s</p>
			<p>Due date: %s</p>
			<p>%s</p>
			</body></html>
			""";

	public byte[] render(PdfJob job) {
		String logo = job.logoUrl() == null ? "" : "<img src=\"" + job.logoUrl() + "\" style=\"height: 40px\" />";
		String html = TEMPLATE.formatted(logo, job.number(), job.customerName(), job.amount(), job.dueDate(),
				job.notes() == null ? "" : job.notes());
		try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			PdfRendererBuilder builder = new PdfRendererBuilder();
			builder.useFastMode();
			builder.withHtmlContent(html, null);
			builder.toStream(out);
			builder.run();
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
