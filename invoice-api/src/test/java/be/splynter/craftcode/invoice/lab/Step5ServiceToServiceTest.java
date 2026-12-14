package be.splynter.craftcode.invoice.lab;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import static be.splynter.craftcode.invoice.TestUsers.alice;
import static be.splynter.craftcode.invoice.TestUsers.bob;
import static be.splynter.craftcode.invoice.TestUsers.partner;
import static be.splynter.craftcode.invoice.TestUsers.viaGateway;
import static be.splynter.craftcode.invoice.TestUsers.viaReportingService;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Step 5: OAuth/OIDC and mTLS between services (deck: "Step 5: from threat to check").
 * These tests are RED on step-5-start. Make them green.
 *
 * The audience tests send real signed tokens: this test plays Keycloak's key endpoint (JWKS),
 * so the API checks signature, issuer, expiry and audience exactly as in production.
 * The mTLS tests put a client certificate on the request, as Tomcat does after a TLS handshake.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class Step5ServiceToServiceTest {

	private static final String ISSUER = "http://localhost:18180/realms/invoices";
	private static final RSAKey KEY = key();
	private static final HttpServer KEYCLOAK = jwks();

	@DynamicPropertySource
	static void keycloak(DynamicPropertyRegistry registry) {
		registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
		registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
				() -> "http://127.0.0.1:" + KEYCLOAK.getAddress().getPort() + "/certs");
	}

	@AfterAll
	static void stop() {
		KEYCLOAK.stop(0);
	}

	@Autowired MockMvc mvc;

	/** An access token for alice, signed like Keycloak signs it, for the given audiences. */
	private static String tokenFor(String... audiences) throws JOSEException {
		JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
				.issuer(ISSUER)
				.subject("alice-id")
				.claim("preferred_username", "alice")
				.claim("org", "acme")
				.claim("roles", List.of("employee"))
				.issueTime(new Date())
				.expirationTime(Date.from(Instant.now().plusSeconds(300)));
		if (audiences.length > 0) {
			claims.audience(List.of(audiences));
		}
		SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(), claims.build());
		jwt.sign(new RSASSASigner(KEY));
		return jwt.serialize();
	}

	// E · replayed token -> audience check
	// "The API shall reject a token issued for another audience."

	@Test
	@DisplayName("E · A token for the invoice API is accepted")
	void aTokenForTheInvoiceApiIsAccepted() throws Exception {
		mvc.perform(get("/api/invoices").header("Authorization", "Bearer " + tokenFor("invoice-api")))
				.andExpect(status().isOk());
	}

	@Test
	@DisplayName("E · A token for another service (the reporting API) is rejected: 401")
	void aTokenForAnotherServiceIsRejected() throws Exception {
		mvc.perform(get("/api/invoices").header("Authorization", "Bearer " + tokenFor("reporting-api")))
				.andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("E · A token without an audience is rejected: 401")
	void aTokenWithoutAudienceIsRejected() throws Exception {
		mvc.perform(get("/api/invoices").header("Authorization", "Bearer " + tokenFor()))
				.andExpect(status().isUnauthorized());
	}

	// S · fake service -> mTLS, a certificate per service
	// "Partner calls shall only be accepted from the API gateway, proven by its client certificate."

	@Test
	@DisplayName("S · A partner call without a client certificate (around the gateway) is rejected: 403")
	void partnerCallWithoutClientCertificateIsRejected() throws Exception {
		mvc.perform(get("/api/partner/invoices").with(partner("acme")))
				.andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("S · A partner call with the certificate of another service is rejected: 403")
	void partnerCallWithTheCertificateOfAnotherServiceIsRejected() throws Exception {
		mvc.perform(get("/api/partner/invoices").with(partner("acme")).with(viaReportingService()))
				.andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("S · A partner call through the gateway (its client certificate) is accepted")
	void partnerCallThroughTheGatewayIsAccepted() throws Exception {
		mvc.perform(get("/api/partner/invoices").with(partner("acme")).with(viaGateway()))
				.andExpect(status().isOk());
	}

	@Test
	@DisplayName("S · A call of the mobile app without a client certificate (around the gateway and its quota) is rejected: 403")
	void mobileCallWithoutClientCertificateIsRejected() throws Exception {
		mvc.perform(get("/api/mobile/invoices").with(bob()))
				.andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("S · Employees (web app, behind nginx) need no client certificate")
	void employeesNeedNoClientCertificate() throws Exception {
		mvc.perform(get("/api/invoices").with(alice())).andExpect(status().isOk());
	}

	// R · no caller identity -> log the caller from the certificate
	// "The API shall log the calling service, from its certificate, for every partner call."

	@Test
	@DisplayName("R · The calling service, from its certificate, is logged")
	void theCallingServiceIsLogged(CapturedOutput output) throws Exception {
		mvc.perform(get("/api/partner/invoices").with(partner("acme")).with(viaGateway()));
		assertThat(output.getAll()).containsPattern("api-gateway.*/api/partner/invoices|/api/partner/invoices.*api-gateway");
	}

	private static RSAKey key() {
		try {
			return new RSAKeyGenerator(2048).keyID("step5").generate();
		}
		catch (JOSEException e) {
			throw new IllegalStateException(e);
		}
	}

	private static HttpServer jwks() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			byte[] body = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
			server.createContext("/certs", exchange -> {
				exchange.getResponseHeaders().add("Content-Type", "application/json");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
				exchange.close();
			});
			server.start();
			return server;
		}
		catch (java.io.IOException e) {
			throw new IllegalStateException(e);
		}
	}
}
