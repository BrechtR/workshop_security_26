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

	/** A comment is a few hundred characters: 16 KB is plenty. Bigger messages close the socket. */
	private static final int MAX_MESSAGE = 16 * 1024;

	private final StompAuthenticationInterceptor authentication;
	private final StompSubscriptionInterceptor subscriptions;
	private final String[] allowedOrigins;

	public WebSocketConfig(StompAuthenticationInterceptor authentication, StompSubscriptionInterceptor subscriptions,
			@Value("${app.websocket.allowed-origins:http://localhost:4200}") String[] allowedOrigins) {
		this.authentication = authentication;
		this.subscriptions = subscriptions;
		this.allowedOrigins = allowedOrigins;
	}

	@Override
	public void registerStompEndpoints(StompEndpointRegistry registry) {
		// Browsers always send the Origin header on a WebSocket handshake, and CORS does not apply:
		// only our own front-ends may open a socket (against cross-site WebSocket hijacking).
		registry.addEndpoint("/ws").setAllowedOrigins(allowedOrigins);
	}

	@Override
	public void configureMessageBroker(MessageBrokerRegistry registry) {
		registry.enableSimpleBroker("/topic");
		registry.setApplicationDestinationPrefixes("/app");
	}

	@Override
	public void configureClientInboundChannel(ChannelRegistration registration) {
		registration.interceptors(authentication, subscriptions);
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
