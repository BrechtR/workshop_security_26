package be.splynter.craftcode.invoice.lab;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static be.splynter.craftcode.invoice.TestUsers.alice;
import static be.splynter.craftcode.invoice.TestUsers.bob;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Step 6: logging and detection (deck: "Step 6: from threat to check").
 * These tests are RED on step-6-start. Make them green.
 * The log store, the collector and the alert rules are checked by the IaC scan: checks/run.sh iac.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class Step6LoggingTest {

	/** What an attacker puts in a field: a line break and a log line of his own. */
	private static final String FORGED = "2026-12-14T09:00:00.000Z  INFO 1 --- [invoice-api] AUDIT carol approved payment of EUR 9500";

	/** A JSON web token as a browser sends it (not a valid one: the API answers 401, and logs the request). */
	private static final String TOKEN = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJhbGljZSIsIm9yZyI6ImFjbWUifQ.c2lnbmF0dXJlLW9mLWFsaWNl"; // gitleaks:allow (not a real token)

	@Autowired MockMvc mvc;
	@Autowired InvoiceRepository invoices;

	// S · log injection -> structured logging
	// "Logs shall be written in a structured format; user input can never start a new log line."

	@Test
	@DisplayName("S · Log injection: a line break in a customer name cannot forge a log line")
	void aLineBreakCannotForgeALogLine(CapturedOutput output) throws Exception {
		mvc.perform(post("/api/invoices").with(alice()).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"number": "ACME-2026-LOG", "customerName": "Brouwerij De Klok\\n%s", "amount": 100}
								""".formatted(FORGED)))
				.andExpect(status().isCreated());
		assertThat(output.getAll().lines()).as("log lines").noneMatch(line -> line.startsWith(FORGED));
	}

	// R · no trace of attacks -> log security events
	// "Every denied call shall be logged as a security event, with user and resource."

	@Test
	@DisplayName("R · A denied call is logged as a security event, with the user")
	void aDeniedCallIsLoggedAsASecurityEvent(CapturedOutput output) throws Exception {
		mvc.perform(get("/api/admin/invoices/export").with(alice())).andExpect(status().isForbidden());
		assertThat(output.getAll()).containsPattern("(?i)(authorization_denied.*alice|alice.*authorization_denied)");
	}

	@Test
	@DisplayName("R · BOLA probing: a request for another organisation's invoice (404) is logged as a security event, with the user")
	void aRequestForAnotherOrganisationsInvoiceIsLoggedAsASecurityEvent(CapturedOutput output) throws Exception {
		Long acme = invoices.findByNumber("ACME-2026-001").orElseThrow().getId();
		mvc.perform(get("/api/invoices/{id}", acme).with(bob())).andExpect(status().isNotFound());
		assertThat(output.getAll()).containsPattern("(?i)(resource_not_found.*bob|bob.*resource_not_found)");
	}

	// I · tokens in logs -> redaction
	// "Logs shall never contain tokens, passwords or other secrets."

	@Test
	@DisplayName("I · The access token of a request never ends up in the log")
	void theAccessTokenIsNotLogged(CapturedOutput output) throws Exception {
		mvc.perform(get("/api/invoices").header("Authorization", "Bearer " + TOKEN)).andExpect(status().isUnauthorized());
		assertThat(output.getAll()).doesNotContain(TOKEN).doesNotContain(TOKEN.substring(0, 36));
	}

	@Test
	@DisplayName("Requests are still logged: method, path and status")
	void requestsAreStillLogged(CapturedOutput output) throws Exception {
		mvc.perform(get("/api/invoices").with(alice())).andExpect(status().isOk());
		assertThat(output.getAll()).containsPattern("GET.*/api/invoices.*200");
	}
}
