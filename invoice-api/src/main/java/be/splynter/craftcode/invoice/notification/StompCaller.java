package be.splynter.craftcode.invoice.notification;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.security.Principal;

/**
 * The caller on a WebSocket: the user that {@link StompAuthenticationInterceptor} put on the session at CONNECT.
 * {@code CurrentUser} does not work here: it reads the security context of an HTTP request, and STOMP messages
 * are handled on other threads, without one.
 */
final class StompCaller {

	private StompCaller() {
	}

	static String username(Principal user) {
		String name = token(user).getToken().getClaimAsString("preferred_username");
		return name != null ? name : user.getName();
	}

	/** The organisation of the caller: the "org" claim of the access token. */
	static String org(Principal user) {
		String org = token(user).getToken().getClaimAsString("org");
		if (org == null || org.isBlank()) {
			throw new AccessDeniedException("Token without org claim");
		}
		return org;
	}

	private static JwtAuthenticationToken token(Principal user) {
		if (user instanceof JwtAuthenticationToken token) {
			return token;
		}
		throw new AccessDeniedException("No authenticated caller on this session");
	}
}
