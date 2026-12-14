package be.splynter.craftcode.invoice.invoice;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Step 7: search and sort the invoices of an organisation.
 * A hand-written JPQL query: the search box and the sortable columns of the list.
 */
@Repository
public class InvoiceSearch {

	private final EntityManager em;

	public InvoiceSearch(EntityManager em) {
		this.em = em;
	}

	public List<Invoice> search(String orgId, String query, String sort, int page, int size) {
		String jpql = "select i from Invoice i where i.orgId = '" + orgId + "'"
				+ " and lower(i.customerName) like '%" + query.toLowerCase() + "%'"
				+ " order by i." + sort;
		return em.createQuery(jpql, Invoice.class)
				.setFirstResult(page * size)
				.setMaxResults(size)
				.getResultList();
	}

	public long count(String orgId, String query) {
		String jpql = "select count(i) from Invoice i where i.orgId = '" + orgId + "'"
				+ " and lower(i.customerName) like '%" + query.toLowerCase() + "%'";
		return em.createQuery(jpql, Long.class).getSingleResult();
	}
}
