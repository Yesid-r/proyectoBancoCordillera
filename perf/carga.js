// Medición de rendimiento con k6: 20 usuarios concurrentes por escenario.
//  - consulta: GET de la cuenta 7788 (100.000+ transferencias), tanto la primera página
//    como páginas profundas elegidas al azar (cursor construido en cualquier punto del año).
//  - registro: POST de 20 usuarios desde 20 cuentas distintas (caso típico). Umbral p95 < 400 ms.
//  - registro_misma_cuenta: POST de 20 usuarios desde la misma cuenta 7788; compiten por la
//    misma fila (peor caso del bloqueo FOR UPDATE). Se reporta sin umbral: ver RIESGOS.md.
import http from 'k6/http';
import encoding from 'k6/encoding';
import { check } from 'k6';
import { uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const URL = `${BASE}/api/v1/cuentas/7788/transferencias`;
const CABECERAS = { 'X-Cliente-Id': 'E-5521', 'Content-Type': 'application/json' };
// La semilla cubre ~347 días; se elige un punto dentro de ese rango.
const UN_ANO_MS = 340 * 24 * 3600 * 1000;

export const options = {
  scenarios: {
    consulta: { executor: 'constant-vus', vus: 20, duration: '30s', exec: 'consulta', tags: { escenario: 'consulta' } },
    registro: {
      executor: 'constant-vus', vus: 20, duration: '30s', startTime: '35s', exec: 'registro',
      tags: { escenario: 'registro' },
    },
    registro_misma_cuenta: {
      executor: 'constant-vus', vus: 20, duration: '30s', startTime: '70s', exec: 'registroMismaCuenta',
      tags: { escenario: 'registro_misma_cuenta' },
    },
  },
  thresholds: {
    'http_req_duration{escenario:consulta}': ['p(95)<300'],
    'http_req_duration{escenario:registro}': ['p(95)<400'],
    'checks{escenario:consulta}': ['rate>0.99'],
    'checks{escenario:registro}': ['rate>0.99'],
    // Solo informativos (siempre se cumplen): hacen que k6 muestre las cifras del peor caso.
    'http_req_duration{escenario:registro_misma_cuenta}': ['max>=0'],
    'checks{escenario:registro_misma_cuenta}': ['rate>=0'],
  },
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

/** Cursor de una posición cualquiera del último año: equivale a pedir una página profunda. */
function cursorAlAzar() {
  const micros = (Date.now() - Math.floor(Math.random() * UN_ANO_MS)) * 1000;
  return encoding.b64encode(`${micros}:ffffffff-ffff-ffff-ffff-ffffffffffff`, 'rawurl');
}

export function consulta() {
  const profunda = Math.random() < 0.5;
  const url = profunda ? `${URL}?tamano=50&cursor=${cursorAlAzar()}` : `${URL}?tamano=50`;
  const r = http.get(url, { headers: CABECERAS, tags: { pagina: profunda ? 'profunda' : 'primera' } });
  check(r, {
    'consulta 200': (x) => x.status === 200,
    'consulta trae 50': (x) => x.json('transferencias').length === 50,
  });
}

function registrar(cuentaId) {
  const r = http.post(
    `${BASE}/api/v1/cuentas/${cuentaId}/transferencias`,
    JSON.stringify({ cuentaDestino: '7012345678', bancoDestino: '0013', monto: 1000, descripcion: 'Prueba de carga' }),
    { headers: { ...CABECERAS, 'Idempotency-Key': uuidv4() } },
  );
  check(r, { 'registro 201': (x) => x.status === 201 });
}

/** Cada usuario virtual transfiere desde su propia cuenta (9001 a 9020). */
export function registro() {
  registrar(9000 + (((__VU - 1) % 20) + 1));
}

export function registroMismaCuenta() {
  registrar(7788);
}
