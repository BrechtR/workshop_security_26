package be.splynter.craftcode.invoice.lab;

import be.splynter.craftcode.invoice.audit.AuditEntry;
import be.splynter.craftcode.invoice.audit.AuditRepository;
import be.splynter.craftcode.invoice.invoice.Invoice;
import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static be.splynter.craftcode.invoice.TestUsers.alice;
import static be.splynter.craftcode.invoice.TestUsers.bob;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Version 0: "internal, so safe?" (deck: "Version 0: from threat to check").
 * These tests are RED on step-0-start. Make them green.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Step0SecurityTest {

	@Autowired MockMvc mvc;
	@Autowired InvoiceRepository invoices;
	@Autowired AuditRepository audit;

	private Long acmeInvoiceId() {
		return invoices.findByNumber("ACME-2026-001").orElseThrow().getId();
	}

	// I · IDOR -> ownership in the query
	// "The API shall return an invoice only when it belongs to the caller's organisation."

	@Test
	@DisplayName("I · Bob (globex) cannot read an invoice of acme: 404")
	void bobCannotReadAnInvoiceOfAcme() throws Exception {
		mvc.perform(get("/api/invoices/{id}", acmeInvoiceId()).with(bob()))
				.andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("I · Bob (globex) cannot get the reminder text of an acme invoice: 404")
	void bobCannotReadTheReminderOfAcme() throws Exception {
		mvc.perform(get("/api/invoices/{id}/reminder", acmeInvoiceId()).with(bob()))
				.andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("T · Bob (globex) cannot change an invoice of acme: 404, and nothing changes")
	void bobCannotChangeAnInvoiceOfAcme() throws Exception {
		Long id = acmeInvoiceId();
		mvc.perform(put("/api/invoices/{id}", id).with(bob())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"number":"ACME-2026-001","customerName":"Brouwerij De Klok",
								 "customerEmail":"pay-here@attacker.example","amount":1250.00,"dueDate":"2026-11-30"}"""))
				.andExpect(status().isNotFound());
		assertThat(invoices.findById(id).map(Invoice::getCustomerEmail))
				.contains("boekhouding@declok.example");
	}

	@Test
	@DisplayName("T · Bob (globex) cannot send an invoice of acme: 404")
	void bobCannotSendAnInvoiceOfAcme() throws Exception {
		mvc.perform(post("/api/invoices/{id}/send", acmeInvoiceId()).with(bob()))
				.andExpect(status().isNotFound());
	}

	// R · no audit log -> audit trail
	// "When an employee changes an invoice, the API shall log who, what and when."

	@Test
	@DisplayName("R · Changing an invoice writes an audit entry: who, what, when")
	void changingAnInvoiceWritesAnAuditEntry() throws Exception {
		Long id = invoices.findByNumber("ACME-2026-002").orElseThrow().getId();
		mvc.perform(put("/api/invoices/{id}", id).with(alice())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"number":"ACME-2026-002","customerName":"Fietsen Vermeulen",
								 "customerEmail":"info@vermeulen.example","amount":1480.50,"dueDate":"2026-12-31"}"""))
				.andExpect(status().isOk());

		List<AuditEntry> entries = audit.findByInvoiceIdOrderByAt(id);
		assertThat(entries).singleElement().satisfies(entry -> {
			assertThat(entry.getActor()).isEqualTo("alice");
			assertThat(entry.getOrgId()).isEqualTo("acme");
			assertThat(entry.getAction()).isEqualTo("INVOICE_UPDATED");
			assertThat(entry.getAt()).isNotNull();
		});
	}

	@Test
	@DisplayName("R · Creating and sending an invoice also write audit entries")
	void creatingAndSendingWriteAuditEntries() throws Exception {
		String body = mvc.perform(post("/api/invoices").with(alice())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"number":"ACME-2026-200","customerName":"Garage Janssens","amount":10.00}"""))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		Long id = Long.valueOf(com.jayway.jsonpath.JsonPath.read(body, "$.id").toString());
		mvc.perform(post("/api/invoices/{id}/send", id).with(alice())).andExpect(status().isOk());

		assertThat(audit.findByInvoiceIdOrderByAt(id))
				.extracting(AuditEntry::getAction)
				.containsExactly("INVOICE_CREATED", "INVOICE_SENT");
	}

	// T · poisoned dependency -> dependency scanning (the real check is the SCA job: Trivy)
	// This test shows what the vulnerable commons-text version does with user input.

	@Test
	@DisplayName("T · A lookup in user input is not executed (Text4Shell, CVE-2022-42889)")
	void reminderDoesNotExecuteLookupsFromUserInput() throws Exception {
		Invoice invoice = invoices.findByNumber("ACME-2026-001").orElseThrow();
		invoice.setNotes("Reference: ${dns:address|localhost}");
		invoices.save(invoice);

		mvc.perform(get("/api/invoices/{id}/reminder", invoice.getId()).with(alice()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("${dns:address|localhost}")));
	}

	@Test
	@DisplayName("I · Upgrading is not enough: user input must never be a template (${sys:...}, ${env:...})")
	void reminderDoesNotLeakSystemProperties() throws Exception {
		Invoice invoice = invoices.findByNumber("ACME-2026-001").orElseThrow();
		invoice.setNotes("Reference: ${sys:java.version}");
		invoices.save(invoice);

		mvc.perform(get("/api/invoices/{id}/reminder", invoice.getId()).with(alice()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("${sys:java.version}")));
	}
}
