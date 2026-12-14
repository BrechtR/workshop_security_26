package be.splynter.craftcode.invoice.notification;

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

	/** 10 MB: later we want to send attachments over the socket too. */
	private static final int MAX_MESSAGE = 10 * 1024 * 1024;

	private final StompAuthenticationInterceptor authentication;

	public WebSocketConfig(StompAuthenticationInterceptor authentication) {
		this.authentication = authentication;
	}

	@Override
	public void registerStompEndpoints(StompEndpointRegistry registry) {
		// The SPA, the mobile app and our test tools all connect, from wherever they run.
		registry.addEndpoint("/ws").setAllowedOriginPatterns("*");
	}

	@Override
	public void configureMessageBroker(MessageBrokerRegistry registry) {
		registry.enableSimpleBroker("/topic");
		registry.setApplicationDestinationPrefixes("/app");
	}

	@Override
	public void configureClientInboundChannel(ChannelRegistration registration) {
		registration.interceptors(authentication);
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
