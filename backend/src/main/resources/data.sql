INSERT INTO cuenta (id, numero, cliente_id, titular, tipo, saldo, exenta_gmf) VALUES
    (1001, '4520001001', 'P-1001', 'Laura Gómez',                      'AHORROS',   2500000,   TRUE),
    (1002, '4520001002', 'P-1001', 'Laura Gómez',                      'CORRIENTE', 1000000,   FALSE),
    (2001, '4520002001', 'P-2001', 'Andrés Ríos',                      'AHORROS',   350000,    FALSE),
    (7788, '4520007788', 'E-5521', 'Distribuidora Nogal S.A.S.',       'CORRIENTE', 184300000, FALSE)
ON CONFLICT (id) DO NOTHING;
