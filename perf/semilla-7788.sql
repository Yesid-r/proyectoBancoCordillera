-- Carga 100.000 transferencias históricas en la cuenta de recaudo 7788 (E-5521),
-- repartidas en el último año, para medir la consulta con volumen.
-- Es idempotente: solo inserta si la cuenta tiene menos de 100.000.
INSERT INTO transferencia (id, cuenta_origen_id, cuenta_destino, banco_destino, monto, gmf, total_debitado,
                           saldo_posterior, descripcion, creada_en, cliente_id, idempotency_key, hash_solicitud)
SELECT gen_random_uuid(),
       7788,
       lpad((7000000000 + (n % 900000))::text, 10, '0'),
       (ARRAY['0001', '0013', '0023', '0051', '0060'])[1 + n % 5],
       1000 + (n % 2000) * 1000,
       ((1000 + (n % 2000) * 1000) * 4 + 500) / 1000,
       (1000 + (n % 2000) * 1000) + ((1000 + (n % 2000) * 1000) * 4 + 500) / 1000,
       184300000,
       'Pago proveedor ' || n,
       now() - interval '1 day' - (n * interval '5 minutes'),
       'E-5521',
       gen_random_uuid(),
       repeat(md5(n::text), 2)
FROM generate_series(1, 100000) AS n
WHERE (SELECT count(*) FROM transferencia WHERE cuenta_origen_id = 7788) < 100000;

-- 20 cuentas corrientes adicionales de la misma empresa, solo para la prueba de carga:
-- permiten medir 20 registros concurrentes desde cuentas distintas (caso típico).
INSERT INTO cuenta (id, numero, cliente_id, titular, tipo, saldo, exenta_gmf)
SELECT 9000 + n, '452000' || (9000 + n), 'E-5521', 'Distribuidora Nogal S.A.S.', 'CORRIENTE', 184300000, FALSE
FROM generate_series(1, 20) AS n
ON CONFLICT (id) DO NOTHING;

ANALYZE transferencia;
