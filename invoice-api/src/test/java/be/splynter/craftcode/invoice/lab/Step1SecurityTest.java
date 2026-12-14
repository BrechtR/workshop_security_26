package be.splynter.craftcode.invoice.lab;

import be.splynter.craftcode.invoice.invoice.Invoice;
import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import be.splynter.craftcode.invoice.invoice.InvoiceStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static be.splynter.craftcode.invoice.TestUsers.alice;
import static be.splynter.craftcode.invoice.TestUsers.carol;
import static be.splynter.craftcode.invoice.TestUsers.partner;
import static be.splynter.craftcode.invoice.TestUsers.viaGateway;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Step 1: the API goes public (deck: "Step 1: from threat to check").
 * These tests are RED on step-1-start. Make them green.
 * The rate limit (D) is checked against the running gateway: see checks/dast.sh.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Step1SecurityTest {

	@Autowired MockMvc mvc;
	@Autowired InvoiceRepository invoices;

	private Invoice acmeInvoice() {
		return invoices.findByNumber("ACME-2026-001").orElseThrow();
	}

	// I · BOLA -> object-level check in every handler
	// "On every request, the API shall verify that the caller owns the requested invoice."

	@Test
	@DisplayName("I · BOLA: the ERP of globex cannot read an invoice of acme: 404")
	void partnerCannotReadAnInvoiceOfAnotherOrganisation() throws Exception {
		mvc.perform(get("/api/partner/invoices/{id}", acmeInvoice().getId()).with(partner("globex")).with(viaGateway()))
				.andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("I · The ERP of acme can read its own invoice")
	void partnerReadsItsOwnInvoice() throws Exception {
		mvc.perform(get("/api/partner/invoices/{id}", acmeInvoice().getId()).with(partner("acme")).with(viaGateway()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.number").value("ACME-2026-001"));
	}

	// T · mass assignment -> bind to a request record, not the entity
	// "The API shall accept only the fields defined for each request and reject unknown fields."

	@Test
	@DisplayName("T · Mass assignment: a partner cannot create an invoice that is already PAID: 400")
	void partnerCannotSetTheStatus() throws Exception {
		mvc.perform(post("/api/partner/invoices").with(partner("globex")).with(viaGateway())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"number":"GLOBEX-2026-900","customerName":"Stad Gent","amount":10.00,"status":"PAID"}"""))
				.andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("T · Mass assignment: a partner cannot overwrite an existing invoice by sending its id: 400")
	void partnerCannotOverwriteAnInvoiceById() throws Exception {
		Invoice acme = acmeInvoice();
		mvc.perform(post("/api/partner/invoices").with(partner("globex")).with(viaGateway())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"id":%d,"number":"GLOBEX-2026-901","customerName":"Taken over","amount":1.00}"""
								.formatted(acme.getId())))
				.andExpect(status().isBadRequest());
		assertThat(invoices.findById(acme.getId()).orElseThrow().getOrgId()).isEqualTo("acme");
	}

	@Test
	@DisplayName("T · Mass assignment: an employee cannot move an invoice to another organisation: 400")
	void employeeCannotChangeTheOrganisation() throws Exception {
		Invoice acme = acmeInvoice();
		mvc.perform(put("/api/invoices/{id}", acme.getId()).with(alice())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"number":"ACME-2026-001","customerName":"Brouwerij De Klok","amount":1250.00,
								 "orgId":"globex"}"""))
				.andExpect(status().isBadRequest());
		assertThat(invoices.findById(acme.getId()).orElseThrow().getOrgId()).isEqualTo("acme");
	}

	@Test
	@DisplayName("T · Mass assignment: an employee cannot mark an invoice as PAID through an update: 400")
	void employeeCannotSetTheStatusThroughAnUpdate() throws Exception {
		Invoice draft = invoices.findByNumber("ACME-2026-002").orElseThrow();
		mvc.perform(put("/api/invoices/{id}", draft.getId()).with(alice())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"number":"ACME-2026-002","customerName":"Fietsen Vermeulen","amount":480.50,
								 "status":"PAID"}"""))
				.andExpect(status().isBadRequest());
		assertThat(invoices.findById(draft.getId()).orElseThrow().getStatus()).isEqualTo(InvoiceStatus.DRAFT);
	}

	// E · hidden admin endpoint -> method security on every endpoint
	// "Every endpoint shall declare the authority it requires." (see also Step1ArchitectureTest)

	@Test
	@DisplayName("E · BFLA: an employee cannot call the admin export: 403")
	void employeeCannotCallTheAdminExport() throws Exception {
		mvc.perform(get("/api/admin/invoices/export").with(alice()))
				.andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("E · BFLA: an employee cannot read the audit trail of all organisations: 403")
	void employeeCannotReadTheAuditTrail() throws Exception {
		mvc.perform(get("/api/admin/audit").with(alice()))
				.andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("E · An administrator can call the admin export")
	void adminCanCallTheAdminExport() throws Exception {
		mvc.perform(get("/api/admin/invoices/export").with(carol()))
				.andExpect(status().isOk());
	}

	@Test
	@DisplayName("E · BFLA: a partner token cannot use the employee API: 403")
	void partnerCannotUseTheEmployeeApi() throws Exception {
		mvc.perform(get("/api/invoices").with(partner("acme")).with(viaGateway()))
				.andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("E · BFLA: an employee token cannot use the partner API: 403")
	void employeeCannotUseThePartnerApi() throws Exception {
		mvc.perform(get("/api/partner/invoices").with(alice()))
				.andExpect(status().isForbidden());
	}
}
