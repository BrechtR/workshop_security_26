package be.splynter.craftcode.invoice.audit;

import be.splynter.craftcode.invoice.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/** Writes the audit trail: who did what to which invoice, and when. Who comes from the access token. */
@Service
public class AuditService {

	private final AuditRepository audit;
	private final CurrentUser currentUser;

	public AuditService(AuditRepository audit, CurrentUser currentUser) {
		this.audit = audit;
		this.currentUser = currentUser;
	}

	/** Must run in the transaction of the change itself: no change without its audit entry. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void record(String action, Long invoiceId) {
		audit.save(new AuditEntry(Instant.now(), currentUser.username(), currentUser.org(), action, invoiceId));
	}
}
