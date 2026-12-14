package be.splynter.craftcode.invoice.audit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditRepository extends JpaRepository<AuditEntry, Long> {

	List<AuditEntry> findByInvoiceIdOrderByAt(Long invoiceId);
}
