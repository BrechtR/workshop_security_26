package be.splynter.craftcode.invoice.lab;

import be.splynter.craftcode.invoice.invoice.Invoice;
import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import be.splynter.craftcode.invoice.invoice.InvoiceStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static be.splynter.craftcode.invoice.TestUsers.alice;
import static be.splynter.craftcode.invoice.TestUsers.bob;
import static be.splynter.craftcode.invoice.TestUsers.carol;
import static be.splynter.craftcode.invoice.TestUsers.viaGateway;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Step 2: a mobile app for customers (deck: "Step 2: from threat to check").
 * These tests are RED on step-2-start. Make them green.
 * The app itself (mobile/) is checked by Semgrep, Keycloak and the gateway by checks/dast.sh,
 * the quota per user by Step2RateLimitTest in the api-gateway.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Step2SecurityTest {

	@Autowired MockMvc mvc;
	@Autowired InvoiceRepository invoices;

	private Invoice acmeDraft() {
		return invoices.findByNumber("ACME-2026-002").orElseThrow();
	}

	// E · role flag on the device -> roles from the token only
	// "The API shall take roles from the token, never from app data."

	@Test
	@DisplayName("E · A role header sent by the app does not make alice an administrator: 403")
	void roleHeaderFromTheAppIsIgnored() throws Exception {
		mvc.perform(post("/api/mobile/invoices/{id}/mark-paid", acmeDraft().getId()).with(alice()).with(viaGateway())
						.header("X-App-Role", "admin"))
				.andExpect(status().isForbidden());
		assertThat(invoices.findById(acmeDraft().getId()).orElseThrow().getStatus()).isEqualTo(InvoiceStatus.DRAFT);
	}

	@Test
	@DisplayName("E · An administrator (role in the token) marks an invoice as paid, without any header")
	void adminFromTheTokenMarksAnInvoicePaid() throws Exception {
		mvc.perform(post("/api/mobile/invoices/{id}/mark-paid", acmeDraft().getId()).with(carol()).with(viaGateway()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PAID"));
	}

	@Test
	@DisplayName("I · An administrator of another organisation cannot mark an acme invoice as paid: 404")
	void adminOfAnotherOrganisationCannotMarkPaid() throws Exception {
		var globexAdmin = be.splynter.craftcode.invoice.TestUsers.user("dave", "globex", "employee", "admin");
		mvc.perform(post("/api/mobile/invoices/{id}/mark-paid", acmeDraft().getId()).with(globexAdmin).with(viaGateway())
						.header("X-App-Role", "admin"))
				.andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("The phone shows only the open invoices of my own organisation")
	void phoneShowsOpenInvoicesOfMyOrganisation() throws Exception {
		mvc.perform(get("/api/mobile/invoices").with(bob()).with(viaGateway()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].number").value(org.hamcrest.Matchers.everyItem(
						org.hamcrest.Matchers.startsWith("GLOBEX"))))
				.andExpect(jsonPath("$[*].status").value(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.hasItem("PAID"))));
	}
}
