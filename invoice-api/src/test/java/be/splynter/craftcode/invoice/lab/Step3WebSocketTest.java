package be.splynter.craftcode.invoice.lab;

import be.splynter.craftcode.invoice.invoice.Invoice;
import be.splynter.craftcode.invoice.invoice.InvoiceRepository;
import be.splynter.craftcode.invoice.notification.NotificationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Step 3: live notifications over WebSockets (deck: "Step 3: from threat to check").
 * These tests are RED on step-3-start. Make them green.
 * They talk to a real server over a real WebSocket, with STOMP on top.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(Step3WebSocketTest.TestTokens.class)
@ExtendWith(OutputCaptureExtension.class)
class Step3WebSocketTest {

	static final String APP = "http://localhost:4200";
	static final Duration QUIET = Duration.ofSeconds(2);

	@LocalServerPort int port;
	@Autowired InvoiceRepository invoices;
	@Autowired NotificationService notifications;

	private final List<StompSession> sessions = new ArrayList<>();

	@AfterEach
	void disconnect() {
		sessions.stream().filter(StompSession::isConnected).forEach(StompSession::disconnect);
	}

	// S · cross-site WebSocket hijacking -> Origin allowlist
	// "A handshake from an origin not on the allowlist shall be rejected."

	@Test
	@DisplayName("S · CSWSH: a handshake from a foreign origin is rejected")
	void handshakeFromAForeignOriginIsRejected() {
		assertThatThrownBy(() -> connect("alice", "https://evil.example")).isInstanceOf(Exception.class);
	}

	@Test
	@DisplayName("S · The Angular app (http://localhost:4200) can connect")
	void theAppCanConnect() throws Exception {
		assertThat(connect("alice", APP).isConnected()).isTrue();
	}

	// I · another customer's topic -> authorize every subscription
	// "Each subscription shall be checked against the caller's tenant."

	@Test
	@DisplayName("I · bob (globex) subscribes to the topic of acme and receives nothing")
	void bobCannotSubscribeToTheTopicOfAcme() throws Exception {
		BlockingQueue<Map<String, Object>> bob = subscribe(connect("bob", APP), NotificationService.topicOf("acme"));
		notifications.invoiceSent(acme(), "alice");
		assertThat(bob.poll(QUIET.toMillis(), TimeUnit.MILLISECONDS)).isNull();
	}

	@Test
	@DisplayName("I · alice receives the events of her own organisation")
	void aliceReceivesTheEventsOfAcme() throws Exception {
		BlockingQueue<Map<String, Object>> alice = subscribe(connect("alice", APP), NotificationService.topicOf("acme"));
		notifications.invoiceSent(acme(), "carol");
		assertThat(alice.poll(5, TimeUnit.SECONDS)).containsEntry("type", "SENT").containsEntry("number", "ACME-2026-001");
	}

	// R · no record of subscriptions -> log every subscription
	// "The service shall log user, topic and time for every subscription."

	@Test
	@DisplayName("R · every subscription is logged with the user and the topic")
	void everySubscriptionIsLogged(CapturedOutput output) throws Exception {
		subscribe(connect("alice", APP), NotificationService.topicOf("acme"));
		Thread.sleep(500);
		assertThat(output.getAll()).containsPattern("(?i)subscri.*alice.*/topic/org\\.acme\\.invoices");
	}

	// E · checked at the handshake only -> check every SUBSCRIBE and SEND
	// "Every SUBSCRIBE and SEND frame shall pass an authorization check."

	@Test
	@DisplayName("E · bob cannot comment on an acme invoice: the acme colleagues receive nothing")
	void bobCannotCommentOnAnInvoiceOfAcme() throws Exception {
		BlockingQueue<Map<String, Object>> alice = subscribe(connect("alice", APP), NotificationService.topicOf("acme"));
		connect("bob", APP).send("/app/invoices.comment", Map.of("invoiceId", acme().getId(), "text", "Pay to IBAN BE00 0000 0000 0000"));
		assertThat(alice.poll(QUIET.toMillis(), TimeUnit.MILLISECONDS)).isNull();
	}

	@Test
	@DisplayName("E · alice comments on her own invoice and her colleagues see it")
	void aliceCommentsOnHerOwnInvoice() throws Exception {
		BlockingQueue<Map<String, Object>> carol = subscribe(connect("carol", APP), NotificationService.topicOf("acme"));
		connect("alice", APP).send("/app/invoices.comment", Map.of("invoiceId", acme().getId(), "text", "Customer pays on Friday"));
		assertThat(carol.poll(5, TimeUnit.SECONDS)).containsEntry("type", "COMMENT").containsEntry("by", "alice");
	}

	// T · client messages trusted -> validate every message
	// "Every incoming message shall be validated against its schema."

	@Test
	@DisplayName("T · alice cannot post a comment in the name of carol")
	void theAuthorComesFromTheTokenNotFromTheMessage() throws Exception {
		BlockingQueue<Map<String, Object>> carol = subscribe(connect("carol", APP), NotificationService.topicOf("acme"));
		connect("alice", APP).send("/app/invoices.comment",
				Map.of("invoiceId", acme().getId(), "author", "carol", "text", "Approved, pay it"));
		Map<String, Object> event = carol.poll(QUIET.toMillis(), TimeUnit.MILLISECONDS);
		assertThat(event == null || "alice".equals(event.get("by"))).as("comment shown as written by carol").isTrue();
	}

	@Test
	@DisplayName("T · a comment without text, or longer than 500 characters, is rejected")
	void invalidCommentsAreRejected() throws Exception {
		BlockingQueue<Map<String, Object>> carol = subscribe(connect("carol", APP), NotificationService.topicOf("acme"));
		StompSession alice = connect("alice", APP);
		alice.send("/app/invoices.comment", Map.of("invoiceId", acme().getId(), "text", ""));
		alice.send("/app/invoices.comment", Map.of("invoiceId", acme().getId(), "text", "x".repeat(501)));
		assertThat(carol.poll(QUIET.toMillis(), TimeUnit.MILLISECONDS)).isNull();
	}

	// D · idle sockets, big messages -> size and connection limits
	// "The service shall limit message size and connections per user."

	@Test
	@DisplayName("D · a message of 200 KB closes the socket")
	void aBigMessageClosesTheSocket() throws Exception {
		StompSession alice = connect("alice", APP);
		try {
			alice.send("/app/invoices.comment", Map.of("invoiceId", acme().getId(), "text", "x".repeat(200_000)));
		}
		catch (Exception closedWhileSending) {
			// fine: the server closed the socket
		}
		Instant until = Instant.now().plusSeconds(5);
		while (alice.isConnected() && Instant.now().isBefore(until)) {
			Thread.sleep(100);
		}
		assertThat(alice.isConnected()).as("socket still open after a 200 KB message").isFalse();
	}

	// ------------------------------------------------------------------ helpers

	private Invoice acme() {
		return invoices.findByNumber("ACME-2026-001").orElseThrow();
	}

	private StompSession connect(String user, String origin) throws Exception {
		WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
		client.setMessageConverter(new JacksonJsonMessageConverter());
		client.setInboundMessageSizeLimit(1024 * 1024);
		WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
		handshake.setOrigin(origin);
		StompHeaders connect = new StompHeaders();
		connect.add("Authorization", "Bearer " + user);
		StompSession session = client.connectAsync(URI.create("ws://localhost:" + port + "/ws"), handshake, connect,
				new StompSessionHandlerAdapter() { }).get(5, TimeUnit.SECONDS);
		sessions.add(session);
		return session;
	}

	@SuppressWarnings("unchecked")
	private BlockingQueue<Map<String, Object>> subscribe(StompSession session, String topic) throws InterruptedException {
		BlockingQueue<Map<String, Object>> received = new LinkedBlockingQueue<>();
		session.subscribe(topic, new StompFrameHandler() {
			@Override
			public Type getPayloadType(StompHeaders headers) {
				return Map.class;
			}

			@Override
			public void handleFrame(StompHeaders headers, Object payload) {
				received.add((Map<String, Object>) payload);
			}
		});
		Thread.sleep(300); // let the broker register the subscription
		return received;
	}

	/** Test tokens: "Bearer alice" is a valid token of alice, as if Keycloak had signed it. */
	@TestConfiguration
	static class TestTokens {
		@Bean
		@Primary
		JwtDecoder testTokens() {
			return token -> switch (token) {
				case "alice" -> jwt(token, "acme", "employee");
				case "bob" -> jwt(token, "globex", "employee");
				case "carol" -> jwt(token, "acme", "employee", "admin");
				default -> throw new BadJwtException("Unknown test token");
			};
		}

		private static Jwt jwt(String user, String org, String... roles) {
			return Jwt.withTokenValue(user).header("alg", "RS256")
					.subject(user + "-id").claim("preferred_username", user).claim("org", org)
					.claim("roles", List.of(roles))
					.issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300)).build();
		}
	}
}
