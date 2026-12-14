-- Two organisations (tenants): acme and globex. Users: see keycloak/realm-invoices.json.
INSERT INTO invoice (org_id, number, customer_name, customer_email, amount, status, due_date, notes, created_by) VALUES
 ('acme',   'ACME-2026-001', 'Brouwerij De Klok',   'boekhouding@declok.example',  1250.00, 'SENT',  DATE '2026-11-30', 'Thank you for your order.', 'alice'),
 ('acme',   'ACME-2026-002', 'Fietsen Vermeulen',   'info@vermeulen.example',       480.50, 'DRAFT', DATE '2026-12-31', NULL,                        'alice'),
 ('acme',   'ACME-2026-003', 'Bakkerij Peeters',    'fin@peeters.example',         3200.00, 'PAID',  DATE '2026-10-15', NULL,                        'alice'),
 ('globex', 'GLOBEX-2026-001', 'Hospital Sint-Jan', 'ap@sintjan.example',         98000.00, 'SENT',  DATE '2026-12-20', 'Framework contract 2026.',  'bob'),
 ('globex', 'GLOBEX-2026-002', 'Stad Gent',         'facturen@gent.example',      15400.00, 'DRAFT', DATE '2027-01-15', NULL,                        'bob');
