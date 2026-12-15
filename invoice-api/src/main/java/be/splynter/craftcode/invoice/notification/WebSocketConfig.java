package be.splynter.craftcode.invoice.notification;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.tomcat.TomcatContextCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

/**
 * Step 3: live notifications over WebSockets, with STOMP on top.
 * In the DFD this is the "Notification service": in production its own service, in the lab a package
 * in the Invoice API so your laptop runs one JVM less.
 *
 * Clients connect to /ws, send a CONNECT frame with "Authorization: Bearer <token>",
 * subscribe to /topic/org.{org}.invoices and send comments to /app/invoices.comment.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

	/**
	 * A comment is at most 500 characters: 16 KB is plenty. A bigger frame closes the socket.
	 * Attachments do not belong on the socket: upload them over HTTP, with their own limits.
	 */
	private static final int MAX_MESSAGE = 16 * 1024;

	private final StompAuthenticationInterceptor authentication;
	private final StompAuthorizationInterceptor authorization;
	private final String[] allowedOrigins;

	public WebSocketConfig(StompAuthenticationInterceptor authentication, StompAuthorizationInterceptor authorization,
			@Value("${websocket.allowed-origins}") String[] allowedOrigins) {
		this.authentication = authentication;
		this.authorization = authorization;
		this.allowedOrigins = allowedOrigins;
	}

	@Override
	public void registerStompEndpoints(StompEndpointRegistry registry) {
		// CSWSH: browsers always send Origin on the handshake and CORS does not apply to WebSockets,
		// so we check it ourselves. Only our own web clients; a handshake from any other origin gets 403.
		registry.addEndpoint("/ws").setAllowedOrigins(allowedOrigins);
	}

	@Override
	public void configureMessageBroker(MessageBrokerRegistry registry) {
		registry.enableSimpleBroker("/topic");
		registry.setApplicationDestinationPrefixes("/app");
	}

	@Override
	public void configureClientInboundChannel(ChannelRegistration registration) {
		// First who you are (CONNECT), then what you may do (every SUBSCRIBE and SEND).
		registration.interceptors(authentication, authorization);
	}

	@Override
	public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
		registration.setMessageSizeLimit(MAX_MESSAGE);
	}

	/** Tomcat's own WebSocket buffer must be as large as the biggest message. */
	@Bean
	TomcatContextCustomizer webSocketBuffer() {
		return context -> context.addParameter("org.apache.tomcat.websocket.textBufferSize", String.valueOf(MAX_MESSAGE));
	}
}
