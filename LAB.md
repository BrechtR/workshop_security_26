# Lab, step 7: back to the data store

> Slides: "Step 7: back to the data store" up to "Step 7: from threat to check".
> This branch contains a solution of step 6. Its tests stay green.

## 1. Draw it: what is new

The invoice list gets a search box, sortable columns and paging. Behind every service is the database,
and that is where the crown jewels are: every customer's invoices.

```
 Server zone
                                 SQL, as "invoices" (superuser)
 (Invoice API) ---------------------------------------------------> [Invoice DB]
   GET /api/invoices/search?q=klok&sort=dueDate&page=0&size=20        invoice, audit_entry
   Flyway migrations at start-up, as "invoices" too
```

| New in the code | What it does |
|---|---|
| `InvoiceSearch` | A hand-written JPQL query: search on customer name, sort on a column, one page. |
| `GET /api/invoices/search` | Search, sort and page through the invoices of your organisation. Returns an `InvoicePage`. |
| `postgres/init/` | Scripts PostgreSQL runs once, when its volume is created. Empty for now. |

## 2. What can go wrong?

| STRIDE | Threat | Where |
|---|---|---|
| S | Every service logs in with the same database account: no way to tell them apart | API → DB |
| T | Injection through string-built queries (JPQL, SQL) | API → DB |
| R | Row changes without an audit trail, or an audit trail the application can rewrite | DB |
| I | Sort and filter parameters reach columns they should not (`sort=` anything) | API → DB |
| D | Unbounded queries: one request loads a whole table | API → DB |
| E | The application account owns the schema, or is a superuser | DB |

## 3. What are we going to do about it? Your assignment

```bash
checks/run.sh tests-in-docker          # or: cd invoice-api && ./mvnw test -Dtest='Step7*'
checks/run.sh sast
```

### Task 1 · T · JPQL injection → bound parameters (stop 1)

> *Queries shall use bound parameters, never string concatenation.*

- Search for `' or 1=1 or '' = '` as alice. Whose invoices do you see? Search for `O'Brien`: a real customer name breaks the query.
- Rewrite `InvoiceSearch` with named parameters (`:org`, `:q` and `setParameter`). JPA's `Criteria API` or a
  Spring Data method (`findByOrgIdAndCustomerNameContainingIgnoreCase(org, q, pageable)`) are fine too.

Tests: `injectionInTheSearchBoxShowsNoOtherOrganisation`, `aQuoteIsJustACharacter`. SAST: `jpql-string-concatenation`.
DAST: "JPQL injection in the search box".

### Task 2 · I · sort column → allowlist (stop 1)

> *Sort and filter fields shall be checked against an allowlist.*

- A column name cannot be a bound parameter. `sort=` goes into the query as it is: any field (`orgId`, `createdBy`),
  or an expression with a subquery.
- Map the sort parameter through an allowlist of the columns of the list (`number`, `customerName`, `amount`, `dueDate`,
  `status`). Anything else: `400 Bad Request`.

Tests: `anUnknownSortColumnIsRejected`, `aSortExpressionIsRejected`, `sortingOnAColumnWorks`. DAST: "unknown sort column".

### Task 3 · D · unbounded queries → paging with a maximum size (stop 2)

> *Every list shall be paged, with a maximum page size.*

- `size=1000000` is accepted. Cap it (at 100). Spring Data's `Pageable` parameter does it for you with
  `spring.data.web.pageable.max-page-size`.
- Semgrep flags every `findAll()` without a `Pageable`: the admin export and the audit trail load whole tables.
  Page them too.

Test: `aPageHoldsAtMost100Invoices`. SAST: `findall-without-pageable`. DAST: "page size is capped".

### Task 4 · S, E, R · one superuser → least-privilege accounts (stop 2)

> *The application account shall have only the rights it needs; migrations run with a separate account.*
> *The audit trail shall be append-only for the application.*

- The API and Flyway both log in as `invoices`, the superuser of the container. A SQL injection anywhere is a
  `DROP TABLE`, or worse (`COPY ... TO PROGRAM`).
- In `postgres/init/`, create two accounts: an **owner** for the migrations (owns the schema) and an **application**
  account with only `SELECT, INSERT, UPDATE` (`ALTER DEFAULT PRIVILEGES FOR ROLE <owner> ...`, and `USAGE` on the sequences).
  The container's superuser becomes `postgres`, used by nobody.
- Spring Boot: `spring.datasource.username` for the application, `spring.flyway.user` for the migrations.
- The audit trail: the application may insert, not update or delete. A PostgreSQL-only migration
  (`spring.flyway.locations=classpath:db/migration,classpath:db/{vendor}`, file in `db/postgresql/`) revokes `UPDATE`.
- New accounts need a new database volume: `docker compose down -v` (the demo data comes back with the migrations).

DAST: "the API's database account cannot drop tables", "cannot change the audit trail".

## 4. Did we do a good job? Check

| Threat → control | Requirement | Check |
|---|---|---|
| T · injection → bound parameters | No string concatenation in queries | Lab tests + SAST + DAST |
| I · sort column → allowlist | Allowlist for sort and filter fields | Lab tests + DAST (400) |
| D · unbounded queries → paging with a maximum | Every list paged, maximum page size | Lab test + SAST + DAST |
| S · one account for all → one account per service | Application ≠ migrations ≠ admin | DAST |
| E · superuser → least privilege | No DDL for the application | DAST (DROP TABLE fails) |
| R · rewritable audit → append-only audit | No UPDATE/DELETE on the audit trail | DAST |

You are done when the tests, `checks/run.sh sast` and `checks/run.sh dast` are green.

## Extra, if you are fast

- **I · tenant isolation in the database:** PostgreSQL row-level security on `org_id` (`CREATE POLICY ... USING (org_id = current_setting('app.org'))`),
  so a forgotten `where orgId = ...` cannot leak another customer's invoices.
- **R · audit per row change:** a trigger that writes every change of `invoice` to an audit table, with the old and new values.
- **I · encryption:** TLS between API and database (`sslmode=verify-full`), and encryption at rest for the volume and the backups.
