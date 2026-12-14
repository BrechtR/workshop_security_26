package be.splynter.craftcode.invoice.invoice;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

	List<Invoice> findByOrgIdOrderByNumber(String orgId);

	Optional<Invoice> findByIdAndOrgId(Long id, String orgId);

	Optional<Invoice> findByNumber(String number);
}
