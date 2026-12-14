package be.splynter.craftcode.invoice.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.naming.InvalidNameException;
import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;
import java.io.IOException;
import java.security.cert.X509Certificate;
import java.util.Optional;

/**
 * Calls from outside (partners, the mobile app) only through the API gateway, proven by its client certificate
 * (mTLS on the internal port). The gateway is where the token check and the quotas of steps 1 and 2 live.
 * Employees (the web app on the internal network, DFD version 0) talk to the API directly: a design choice.
 * Tomcat already checked the chain against our internal CA; here we check *which* service it is, and log it.
 */
@Component
public class GatewayCertificateFilter extends OncePerRequestFilter {

	private static final Logger log = LoggerFactory.getLogger(GatewayCertificateFilter.class);

	private final String gateway;

	public GatewayCertificateFilter(@Value("${app.internal-tls.gateway-cn:api-gateway}") String gateway) {
		this.gateway = gateway;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		String path = request.getRequestURI();
		return !path.startsWith("/api/partner/") && !path.startsWith("/api/mobile/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Optional<String> caller = callerOf(request);
		if (caller.isEmpty() || !caller.get().equals(gateway)) {
			log.warn("Call around the gateway refused: caller={} path={}", caller.orElse("none"), request.getRequestURI());
			response.sendError(HttpServletResponse.SC_FORBIDDEN);
			return;
		}
		// Both identities: the service that called (certificate) and the client the token was issued to.
		log.info("Call via the gateway: caller={} client={} path={}", caller.get(), clientOf(), request.getRequestURI());
		chain.doFilter(request, response);
	}

	/** The client (azp) of the access token: the partner ERP or the mobile app. */
	private static String clientOf() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		return authentication instanceof JwtAuthenticationToken jwt ? jwt.getToken().getClaimAsString("azp") : "none";
	}

	/** The CN of the client certificate, if the caller showed one. */
	private static Optional<String> callerOf(HttpServletRequest request) {
		if (!(request.getAttribute("jakarta.servlet.request.X509Certificate") instanceof X509Certificate[] chain)
				|| chain.length == 0) {
			return Optional.empty();
		}
		try {
			return new LdapName(chain[0].getSubjectX500Principal().getName()).getRdns().stream()
					.filter(rdn -> rdn.getType().equalsIgnoreCase("CN"))
					.map(Rdn::getValue).map(String::valueOf).findFirst();
		}
		catch (InvalidNameException e) {
			return Optional.empty();
		}
	}
}
