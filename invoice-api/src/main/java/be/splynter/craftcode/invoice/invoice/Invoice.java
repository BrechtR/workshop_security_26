package be.splynter.craftcode.invoice.invoice;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "invoice")
public class Invoice {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** The organisation (tenant) that owns this invoice. */
	@Column(name = "org_id", nullable = false)
	private String orgId;

	@Column(nullable = false)
	private String number;

	@Column(name = "customer_name", nullable = false)
	private String customerName;

	@Column(name = "customer_email")
	private String customerEmail;

	@Column(nullable = false)
	private BigDecimal amount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private InvoiceStatus status = InvoiceStatus.DRAFT;

	@Column(name = "due_date")
	private LocalDate dueDate;

	private String notes;

	@Column(name = "created_by")
	private String createdBy;

	public Long getId() { return id; }
	public void setId(Long id) { this.id = id; }
	public String getOrgId() { return orgId; }
	public void setOrgId(String orgId) { this.orgId = orgId; }
	public String getNumber() { return number; }
	public void setNumber(String number) { this.number = number; }
	public String getCustomerName() { return customerName; }
	public void setCustomerName(String customerName) { this.customerName = customerName; }
	public String getCustomerEmail() { return customerEmail; }
	public void setCustomerEmail(String customerEmail) { this.customerEmail = customerEmail; }
	public BigDecimal getAmount() { return amount; }
	public void setAmount(BigDecimal amount) { this.amount = amount; }
	public InvoiceStatus getStatus() { return status; }
	public void setStatus(InvoiceStatus status) { this.status = status; }
	public LocalDate getDueDate() { return dueDate; }
	public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
	public String getNotes() { return notes; }
	public void setNotes(String notes) { this.notes = notes; }
	public String getCreatedBy() { return createdBy; }
	public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
}
