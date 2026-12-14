package be.splynter.craftcode.invoice.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Step 6: one log line per request, for troubleshooting and for the SOC.
 * Runs before Spring Security, so rejected calls are logged too.
 * Only what we need: no headers (Authorization, Cookie), no query string (may hold personal data), no body.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLoggingFilter extends OncePerRequestFilter {

	private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		long start = System.nanoTime();
		try {
			chain.doFilter(request, response);
		}
		finally {
			log.atInfo()
					.setMessage("{} {} -> {}")
					.addArgument(request.getMethod())
					.addArgument(request.getRequestURI())
					.addArgument(response.getStatus())
					.addKeyValue("http.request.method", request.getMethod())
					.addKeyValue("url.path", request.getRequestURI())
					.addKeyValue("http.response.status_code", response.getStatus())
					.addKeyValue("event.duration_ms", (System.nanoTime() - start) / 1_000_000)
					.log();
		}
	}
}
