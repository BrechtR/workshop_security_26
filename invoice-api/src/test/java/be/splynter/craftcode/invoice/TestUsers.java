package be.splynter.craftcode.invoice;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.x509;

/** Access tokens as Keycloak would issue them, without a running Keycloak. */
public final class TestUsers {

	private TestUsers() {
	}

	/** Alice works at Acme. */
	public static JwtRequestPostProcessor alice() {
		return user("alice", "acme", "employee");
	}

	/** Bob works at Globex, another customer of our invoicing service. */
	public static JwtRequestPostProcessor bob() {
		return user("bob", "globex", "employee");
	}

	/** Carol works at Acme and is an administrator of the invoicing service. */
	public static JwtRequestPostProcessor carol() {
		return user("carol", "acme", "employee", "admin");
	}

	/** The ERP system of an organisation: a client credentials token, no user. */
	public static JwtRequestPostProcessor partner(String org) {
		return user("service-account-partner-" + org + "-erp", org, "partner");
	}

	/** Step 5: the request comes over mTLS, with the client certificate of the API gateway. */
	public static RequestPostProcessor viaGateway() {
		return certificate("certs/api-gateway.pem");
	}

	/** Step 5: the client certificate of another internal service. */
	public static RequestPostProcessor viaReportingService() {
		return certificate("certs/reporting-service.pem");
	}

	private static RequestPostProcessor certificate(String resource) {
		try {
			return x509(resource);
		}
		catch (java.io.IOException | java.security.cert.CertificateException e) {
			throw new IllegalStateException(e);
		}
	}

	public static JwtRequestPostProcessor user(String username, String org, String... roles) {
		return jwt()
				.jwt(token -> token
						.subject(username + "-id")
						.claim("preferred_username", username)
						.claim("org", org)
						.claim("roles", java.util.List.of(roles)))
				.authorities(java.util.Arrays.stream(roles)
						.map(r -> (org.springframework.security.core.GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + r.toUpperCase()))
						.toList());
	}
}
