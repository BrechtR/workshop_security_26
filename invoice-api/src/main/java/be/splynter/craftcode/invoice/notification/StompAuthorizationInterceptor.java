package be.splynter.craftcode.invoice.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.security.Principal;

/**
 * Authorization per frame, not only at the handshake. Runs after {@link StompAuthenticationInterceptor}.
 * <ul>
 * <li>SUBSCRIBE: only to the topic of the caller's own organisation. Every subscription is logged: user, topic, time.</li>
 * <li>SEND: only to our message handlers (/app/...). The simple broker would otherwise pass a SEND to /topic/...
 * straight on to every subscriber, past every check in the handlers.</li>
 * </ul>
 * A refused frame throws: the client gets an ERROR frame and the session is closed.
 */
@Component
public class StompAuthorizationInterceptor implements ChannelInterceptor {

	private static final Logger log = LoggerFactory.getLogger(StompAuthorizationInterceptor.class);

	@Override
	public Message<?> preSend(Message<?> message, MessageChannel channel) {
		StompHeaderAccessor stomp = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
		if (stomp == null || stomp.getCommand() == null) {
			return message;
		}
		switch (stomp.getCommand()) {
			case SUBSCRIBE -> authorizeSubscribe(stomp.getUser(), stomp.getDestination());
			case SEND -> authorizeSend(stomp.getUser(), stomp.getDestination());
			default -> { }
		}
		return message;
	}

	private void authorizeSubscribe(Principal user, String destination) {
		String username = StompCaller.username(user);
		String org = StompCaller.org(user);
		if (!NotificationService.topicOf(org).equals(destination)) {
			log.warn("SUBSCRIBE denied: user={} org={} topic={}", username, org, safe(destination));
			throw new AccessDeniedException("Not your organisation's topic");
		}
		log.info("SUBSCRIBE allowed: user={} org={} topic={}", username, org, safe(destination));
	}

	private void authorizeSend(Principal user, String destination) {
		if (destination == null || !destination.startsWith("/app/")) {
			log.warn("SEND denied: user={} destination={}", StompCaller.username(user), safe(destination));
			throw new AccessDeniedException("Clients send to /app/... only");
		}
	}

	/** The destination comes from the client: no line breaks or other control characters in our log. */
	private static String safe(String value) {
		return value == null ? null : value.replaceAll("\\p{Cntrl}", "_");
	}
}
