package be.splynter.craftcode.invoice.audit;

import be.splynter.craftcode.invoice.security.CurrentUser;
import org.springframework.stereotype.Service;

import java.time.Instant;

/** Who did what, and when: the caller comes from the token, never from the request body. */
@Service
public class AuditService {

	private final AuditRepository repository;
	private final CurrentUser currentUser;

	public AuditService(AuditRepository repository, CurrentUser currentUser) {
		this.repository = repository;
		this.currentUser = currentUser;
	}

	public void record(String action, Long invoiceId) {
		repository.save(new AuditEntry(Instant.now(), currentUser.username(), currentUser.org(), action, invoiceId));
	}
}
