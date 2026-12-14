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
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Authorize every SUBSCRIBE frame, not only the handshake: a caller may only subscribe to the topic of its own organisation.
 * Every subscription is logged with the user and the topic (R), refused ones as a warning.
 */
@Component
public class StompSubscriptionInterceptor implements ChannelInterceptor {

	private static final Logger log = LoggerFactory.getLogger(StompSubscriptionInterceptor.class);

	@Override
	public Message<?> preSend(Message<?> message, MessageChannel channel) {
		StompHeaderAccessor stomp = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
		if (stomp == null || !StompCommand.SUBSCRIBE.equals(stomp.getCommand())) {
			return message;
		}
		if (!(stomp.getUser() instanceof JwtAuthenticationToken caller)) {
			throw new AccessDeniedException("SUBSCRIBE without an authenticated user");
		}
		String user = caller.getToken().getClaimAsString("preferred_username");
		String destination = stomp.getDestination();
		if (!NotificationService.topicOf(caller.getToken().getClaimAsString("org")).equals(destination)) {
			log.warn("STOMP subscribe refused: user={} destination={}", user, destination);
			throw new AccessDeniedException("Not your organisation's topic");
		}
		log.info("STOMP subscribe: user={} destination={}", user, destination);
		return message;
	}
}
