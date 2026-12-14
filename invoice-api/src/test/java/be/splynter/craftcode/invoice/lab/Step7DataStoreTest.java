package be.splynter.craftcode.invoice.lab;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static be.splynter.craftcode.invoice.TestUsers.alice;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Step 7: back to the data store (deck: "Step 7: from threat to check").
 * These tests are RED on step-7-start. Make them green.
 * The database accounts (S, E, R) are checked against the running PostgreSQL: see checks/dast.sh.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Step7DataStoreTest {

	@Autowired MockMvc mvc;

	/** Calls the search as alice. A server error counts as an answer too (status 500), not as a crash of the test. */
	private MvcResult search(String... params) throws Exception {
		var request = get("/api/invoices/search").with(alice());
		for (int i = 0; i < params.length; i += 2) {
			request = request.param(params[i], params[i + 1]);
		}
		try {
			return mvc.perform(request).andReturn();
		}
		catch (Exception serverError) {
			return null;
		}
	}

	@Test
	@DisplayName("Alice searches her invoices on customer name")
	void aliceSearchesOnCustomerName() throws Exception {
		mvc.perform(get("/api/invoices/search").param("q", "klok").with(alice()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].number").value("ACME-2026-001"))
				.andExpect(jsonPath("$.totalElements").value(1));
	}

	// T · JPQL injection -> bound parameters
	// "Queries shall use bound parameters, never string concatenation."

	@Test
	@DisplayName("T · JPQL injection in the search box does not show invoices of globex")
	void injectionInTheSearchBoxShowsNoOtherOrganisation() throws Exception {
		MvcResult result = search("q", "' or 1=1 or '' = '");
		String body = result == null ? "" : result.getResponse().getContentAsString();
		assertThat(body).doesNotContain("GLOBEX");
		assertThat(result).as("a server error is no answer either").isNotNull();
		assertThat(result.getResponse().getStatus()).isEqualTo(200);
	}

	@Test
	@DisplayName("T · A quote in a customer name is just a character (O'Brien)")
	void aQuoteIsJustACharacter() throws Exception {
		MvcResult result = search("q", "O'Brien");
		assertThat(result).as("a server error is no answer").isNotNull();
		assertThat(result.getResponse().getStatus()).isEqualTo(200);
	}

	// I · sort column -> allowlist
	// "Sort and filter fields shall be checked against an allowlist."

	@Test
	@DisplayName("I · An unknown sort column is rejected: 400")
	void anUnknownSortColumnIsRejected() throws Exception {
		MvcResult result = search("sort", "nonsense");
		assertThat(result).as("a server error is no answer").isNotNull();
		assertThat(result.getResponse().getStatus()).isEqualTo(400);
	}

	@Test
	@DisplayName("I · A sort column with an expression is rejected: 400")
	void aSortExpressionIsRejected() throws Exception {
		MvcResult result = search("sort", "number, (select max(a.actor) from AuditEntry a)");
		assertThat(result).as("a server error is no answer").isNotNull();
		assertThat(result.getResponse().getStatus()).isEqualTo(400);
	}

	@Test
	@DisplayName("I · Sorting on a column of the list works")
	void sortingOnAColumnWorks() throws Exception {
		mvc.perform(get("/api/invoices/search").param("sort", "dueDate").with(alice()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].number").value("ACME-2026-003"));
	}

	// D · unbounded queries -> paging with a maximum size
	// "Every list shall be paged, with a maximum page size."

	@Test
	@DisplayName("D · A page holds at most 100 invoices, whatever the client asks")
	void aPageHoldsAtMost100Invoices() throws Exception {
		mvc.perform(get("/api/invoices/search").param("size", "1000000").with(alice()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.size").value(lessThanOrEqualTo(100)));
	}
}
