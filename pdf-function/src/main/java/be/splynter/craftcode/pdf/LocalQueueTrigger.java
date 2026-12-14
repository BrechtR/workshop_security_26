package be.splynter.craftcode.pdf;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.function.context.FunctionCatalog;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.function.Function;

/**
 * NOT part of the function: this plays the cloud platform on your laptop.
 * In AWS, an SQS event source mapping calls the function, and the function writes to S3.
 * Here we pop messages from the Redis list "pdf-jobs", call the function and write the result to the blob folder.
 * A message that fails 3 times goes to "pdf-jobs-dead" (the dead-letter queue).
 */
@Component
@ConditionalOnProperty(name = "local-platform.enabled", havingValue = "true", matchIfMissing = true)
public class LocalQueueTrigger implements SmartLifecycle {

	private static final Logger log = LoggerFactory.getLogger(LocalQueueTrigger.class);

	private final StringRedisTemplate redis;
	private final FunctionCatalog functions;
	private final Path blob;
	private volatile boolean running;

	public LocalQueueTrigger(StringRedisTemplate redis, FunctionCatalog functions,
			@Value("${local-platform.blob-dir:./blob}") Path blob) {
		this.redis = redis;
		this.functions = functions;
		this.blob = blob;
	}

	@Override
	public void start() {
		running = true;
		// A normal (non-daemon) thread: it keeps the JVM running, like the platform keeps a function warm.
		Thread.ofPlatform().name("local-queue-trigger").daemon(false).start(this::poll);
	}

	private void poll() {
		Function<String, PdfDocument> function = functions.lookup("renderInvoicePdf");
		while (running) {
			try {
				String message = redis.opsForList().rightPop("pdf-jobs", Duration.ofSeconds(2));
				if (message != null) {
					handle(function, message);
				}
			}
			catch (RuntimeException e) {
				if (running) {
					log.warn("Queue not reachable: {}", e.getMessage());
					sleep();
				}
			}
		}
	}

	private void handle(Function<String, PdfDocument> function, String message) {
		for (int attempt = 1; attempt <= 3; attempt++) {
			try {
				PdfDocument pdf = function.apply(message);
				Path target = blob.resolve(pdf.path());
				Files.createDirectories(target.getParent());
				Files.write(target, pdf.content());
				log.info("Stored {}", target);
				return;
			}
			catch (RuntimeException | IOException e) {
				log.warn("Attempt {} failed: {}", attempt, e.getMessage());
			}
		}
		redis.opsForList().leftPush("pdf-jobs-dead", message);
	}

	private void sleep() {
		try {
			Thread.sleep(2000);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	@Override
	public void stop() {
		running = false;
	}

	@Override
	public boolean isRunning() {
		return running;
	}
}
