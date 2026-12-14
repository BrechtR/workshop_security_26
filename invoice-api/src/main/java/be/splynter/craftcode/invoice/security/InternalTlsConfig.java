package be.splynter.craftcode.invoice.security;

import org.apache.catalina.connector.Connector;
import org.apache.coyote.http11.Http11NioProtocol;
import org.apache.tomcat.util.net.SSLHostConfig;
import org.apache.tomcat.util.net.SSLHostConfigCertificate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Step 5: a second port for the internal network, HTTPS with our internal CA (certs/generate.sh).
 * Callers may present a client certificate (client-auth "want"); Tomcat only accepts one signed by our CA.
 * The certificate then is in the request attribute "jakarta.servlet.request.X509Certificate".
 * Port 18080 stays plain HTTP for the web app (behind nginx) and for local development.
 */
@Configuration
public class InternalTlsConfig implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {

	private static final Logger log = LoggerFactory.getLogger(InternalTlsConfig.class);

	private final Path certs;
	private final int port;
	private final String password;

	public InternalTlsConfig(@Value("${app.internal-tls.certs-dir:../certs/out}") Path certs,
			@Value("${app.internal-tls.port:18443}") int port,
			@Value("${app.internal-tls.password:changeit}") String password) {
		this.certs = certs;
		this.port = port;
		this.password = password;
	}

	@Override
	public void customize(TomcatServletWebServerFactory factory) {
		Path keystore = certs.resolve("invoice-api.p12");
		Path truststore = certs.resolve("truststore.p12");
		if (!Files.exists(keystore) || !Files.exists(truststore)) {
			log.warn("No certificates in {}: internal TLS port {} is off (run certs/generate.sh)", certs.toAbsolutePath(), port);
			return;
		}
		SSLHostConfig tls = new SSLHostConfig();
		tls.setCertificateVerification("optional");
		tls.setTruststoreFile(truststore.toAbsolutePath().toString());
		tls.setTruststorePassword(password);
		tls.setTruststoreType("PKCS12");
		SSLHostConfigCertificate certificate = new SSLHostConfigCertificate(tls, SSLHostConfigCertificate.Type.UNDEFINED);
		certificate.setCertificateKeystoreFile(keystore.toAbsolutePath().toString());
		certificate.setCertificateKeystorePassword(password);
		certificate.setCertificateKeystoreType("PKCS12");
		tls.addCertificate(certificate);

		Connector connector = new Connector(Http11NioProtocol.class.getName());
		connector.setPort(port);
		connector.setScheme("https");
		connector.setSecure(true);
		Http11NioProtocol protocol = (Http11NioProtocol) connector.getProtocolHandler();
		protocol.setSSLEnabled(true);
		protocol.addSslHostConfig(tls);
		factory.addAdditionalConnectors(connector);
		log.info("Internal TLS on port {} (client certificates signed by the internal CA)", port);
	}
}
