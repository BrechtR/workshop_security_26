package be.splynter.craftcode.pdf;

import com.sun.net.httpserver.HttpServer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.cloud.function.context.FunctionCatalog;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetSocketAddress;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Step 4: PDFs in a serverless function (deck: "Step 4: from threat to check").
 * These tests are RED on step-4-start. Make them green.
 * The cloud side (queue policy, roles, limits, secrets) is checked by the IaC scan: checks/run.sh iac.
 */
@SpringBootTest(properties = "local-platform.enabled=false")
@ExtendWith(OutputCaptureExtension.class)
class Step4FunctionTest {

	@Autowired FunctionCatalog functions;
	@Autowired JsonMapper json;

	private PdfDocument render(Map<String, Object> event) {
		Function<String, PdfDocument> function = functions.lookup("renderInvoicePdf");
		return function.apply(json.writeValueAsString(event));
	}

	/** A valid event, as the Invoice API sends it. */
	private static Map<String, Object> event() {
		Map<String, Object> event = new LinkedHashMap<>();
		event.put("invoiceId", 1);
		event.put("orgId", "acme");
		event.put("number", "ACME-2026-001");
		event.put("customerName", "Brouwerij De Klok");
		event.put("amount", "1250.00");
		event.put("dueDate", "2026-11-30");
		event.put("notes", "Thank you for your order.");
		event.put("requestedBy", "alice");
		return event;
	}

	private static String text(PdfDocument pdf) throws Exception {
		try (PDDocument document = Loader.loadPDF(pdf.content())) {
			return new PDFTextStripper().getText(document);
		}
	}

	@Test
	@DisplayName("A valid event becomes a PDF in the folder of the organisation")
	void aValidEventBecomesAPdf() throws Exception {
		PdfDocument pdf = render(event());
		assertThat(pdf.path()).isEqualTo("pdfs/acme/ACME-2026-001.pdf");
		assertThat(text(pdf)).contains("ACME-2026-001", "Brouwerij De Klok");
	}

	// T · event injection -> validate every event
	// "The function shall validate every message against a schema before use."

	@Test
	@DisplayName("T · An event that writes outside its folder (../) is rejected")
	void anEventWithPathTraversalIsRejected() {
		Map<String, Object> event = event();
		event.put("orgId", "../../etc");
		assertThatThrownBy(() -> render(event)).isInstanceOf(RuntimeException.class);
	}

	@Test
	@DisplayName("T · An event without the requesting user is rejected")
	void anEventWithoutRequesterIsRejected() {
		Map<String, Object> event = event();
		event.remove("requestedBy");
		assertThatThrownBy(() -> render(event)).isInstanceOf(RuntimeException.class);
	}

	@Test
	@DisplayName("T · HTML in the event is printed as text, not rendered")
	void htmlInTheEventIsPrintedAsText() throws Exception {
		Map<String, Object> event = event();
		event.put("customerName", "<b>PAID</b> Brouwerij De Klok");
		assertThat(text(render(event))).contains("<b>PAID</b>");
	}

	// I · SSRF from the renderer -> no external resources
	// "The PDF renderer shall not load any external resource."

	@Test
	@DisplayName("I · SSRF: the renderer loads no external resource (think: http://169.254.169.254/)")
	void theRendererLoadsNoExternalResource() throws Exception {
		AtomicInteger requests = new AtomicInteger();
		HttpServer metadata = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		metadata.createContext("/", exchange -> {
			requests.incrementAndGet();
			exchange.sendResponseHeaders(404, -1);
			exchange.close();
		});
		metadata.start();
		try {
			String url = "http://127.0.0.1:" + metadata.getAddress().getPort();
			Map<String, Object> event = event();
			event.put("logoUrl", url + "/latest/meta-data/iam/security-credentials/");
			event.put("notes", "<img src=\"" + url + "/notes.png\" />");
			try {
				render(event);
			}
			catch (RuntimeException rejected) {
				// rejecting the event is fine too
			}
			assertThat(requests.get()).as("requests from the renderer").isZero();
		}
		finally {
			metadata.stop(0);
		}
	}

	// R · no trace of the requester -> requester ID in every event
	// "Every PDF job shall log the requesting user ID from the event."

	@Test
	@DisplayName("R · Every PDF job logs who requested it")
	void everyJobLogsTheRequester(CapturedOutput output) {
		render(event());
		assertThat(output.getAll()).containsPattern("(?i)alice").containsPattern("ACME-2026-001");
	}
}
