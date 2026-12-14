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
import java.util.Collections;
import java.util.stream.Collectors;

/**
 * Step 6: one log line per request, for troubleshooting and for the SOC.
 * Runs before Spring Security, so rejected calls are logged too.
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
			// All headers: handy when a partner says "but we did send it".
			String headers = Collections.list(request.getHeaderNames()).stream()
					.map(name -> name + "=" + request.getHeader(name))
					.collect(Collectors.joining(", "));
			log.info(request.getMethod() + " " + request.getRequestURI() + " -> " + response.getStatus()
					+ " in " + (System.nanoTime() - start) / 1_000_000 + " ms [" + headers + "]");
		}
	}
}
