package be.splynter.craftcode.invoice.notification;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.stereotype.Component;

/**
 * Who is on the other end of the socket? A browser cannot send an Authorization header on the WebSocket handshake,
 * so the client sends its access token in the STOMP CONNECT frame. We validate it exactly like the REST API does.
 */
@Component
public class StompAuthenticationInterceptor implements ChannelInterceptor {

	private final JwtDecoder decoder;
	private final JwtAuthenticationConverter converter;

	public StompAuthenticationInterceptor(JwtDecoder decoder, JwtAuthenticationConverter converter) {
		this.decoder = decoder;
		this.converter = converter;
	}

	@Override
	public Message<?> preSend(Message<?> message, MessageChannel channel) {
		StompHeaderAccessor stomp = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
		if (stomp != null && StompCommand.CONNECT.equals(stomp.getCommand())) {
			String header = stomp.getFirstNativeHeader("Authorization");
			if (header == null || !header.startsWith("Bearer ")) {
				throw new AccessDeniedException("CONNECT without a bearer token");
			}
			stomp.setUser(converter.convert(decoder.decode(header.substring("Bearer ".length()))));
		}
		return message;
	}
}
