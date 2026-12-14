package be.splynter.craftcode.invoice.security;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/** Reads the caller from the access token. */
@Component
public class CurrentUser {

	public String username() {
		Jwt jwt = jwt();
		String name = jwt.getClaimAsString("preferred_username");
		return name != null ? name : jwt.getSubject();
	}

	/** The organisation of the caller: the "org" claim that the identity provider puts in the token. */
	public String org() {
		String org = jwt().getClaimAsString("org");
		if (org == null || org.isBlank()) {
			throw new IllegalStateException("Token without org claim");
		}
		return org;
	}

	private Jwt jwt() {
		if (SecurityContextHolder.getContext().getAuthentication().getPrincipal() instanceof Jwt jwt) {
			return jwt;
		}
		throw new IllegalStateException("No JWT caller");
	}
}
