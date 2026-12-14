package be.splynter.craftcode.invoice;

import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static be.splynter.craftcode.invoice.TestUsers.alice;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What the app must do for its users. These tests are green on every branch. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InvoiceApiTest {

	@Autowired MockMvc mvc;
	@Autowired InvoiceRepository invoices;

	@Test
	void anonymousCallerIsRejected() throws Exception {
		mvc.perform(get("/api/invoices")).andExpect(status().isUnauthorized());
	}

	@Test
	void aliceSeesTheInvoicesOfAcme() throws Exception {
		mvc.perform(get("/api/invoices").with(alice()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(3))
				.andExpect(jsonPath("$[0].number").value("ACME-2026-001"));
	}

	@Test
	void aliceOpensHerOwnInvoice() throws Exception {
		Long id = invoices.findByNumber("ACME-2026-002").orElseThrow().getId();
		mvc.perform(get("/api/invoices/{id}", id).with(alice()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.customerName").value("Fietsen Vermeulen"));
	}

	@Test
	void aliceCreatesAnInvoice() throws Exception {
		mvc.perform(post("/api/invoices").with(alice())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"number":"ACME-2026-100","customerName":"Garage Janssens",
								 "customerEmail":"info@janssens.example","amount":99.95,"dueDate":"2027-01-31"}"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("DRAFT"));
	}

	@Test
	void aliceChangesHerOwnInvoice() throws Exception {
		Long id = invoices.findByNumber("ACME-2026-002").orElseThrow().getId();
		mvc.perform(put("/api/invoices/{id}", id).with(alice())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"number":"ACME-2026-002","customerName":"Fietsen Vermeulen BV",
								 "customerEmail":"info@vermeulen.example","amount":480.50,"dueDate":"2026-12-31"}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.customerName").value("Fietsen Vermeulen BV"));
	}

	@Test
	void aliceGetsAReminderText() throws Exception {
		Long id = invoices.findByNumber("ACME-2026-001").orElseThrow().getId();
		mvc.perform(get("/api/invoices/{id}/reminder", id).with(alice()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("ACME-2026-001")));
	}
}
