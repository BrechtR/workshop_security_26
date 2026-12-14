package be.splynter.craftcode.invoice.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Who changed what, and when. */
@Entity
@Table(name = "audit_entry")
public class AuditEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Instant at;

	@Column(nullable = false)
	private String actor;

	@Column(name = "org_id", nullable = false)
	private String orgId;

	/** For example INVOICE_CREATED, INVOICE_UPDATED, INVOICE_SENT. */
	@Column(nullable = false)
	private String action;

	@Column(name = "invoice_id")
	private Long invoiceId;

	protected AuditEntry() {
	}

	public AuditEntry(Instant at, String actor, String orgId, String action, Long invoiceId) {
		this.at = at;
		this.actor = actor;
		this.orgId = orgId;
		this.action = action;
		this.invoiceId = invoiceId;
	}

	public Long getId() { return id; }
	public Instant getAt() { return at; }
	public String getActor() { return actor; }
	public String getOrgId() { return orgId; }
	public String getAction() { return action; }
	public Long getInvoiceId() { return invoiceId; }
}
