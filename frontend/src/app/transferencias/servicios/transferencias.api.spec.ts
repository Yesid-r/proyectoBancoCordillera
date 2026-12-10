import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed, fakeAsync, tick } from '@angular/core/testing';
import { TimeoutError } from 'rxjs';
import { NuevaTransferencia } from '../../core/modelos/transferencia.modelo';
import { TIEMPO_ESPERA_REGISTRO_MS, TransferenciasApi } from './transferencias.api';

const URL = '/api/v1/cuentas/1002/transferencias';
const CUERPO: NuevaTransferencia = { cuentaDestino: '7012345678', bancoDestino: '0013', monto: 250_000 };
const CLAVE = '3f6c1d2e-0000-4000-8000-000000000001';

describe('TransferenciasApi', () => {
  let api: TransferenciasApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(TransferenciasApi);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('sin respuesta en 3 s reintenta hasta 2 veces con la misma Idempotency-Key y cancela la petición anterior', fakeAsync(() => {
    let error: unknown;
    api.registrar(1002, CUERPO, CLAVE).subscribe({ error: (e) => (error = e) });

    for (let intento = 1; intento <= 3; intento++) {
      const req = http.expectOne(URL);
      expect(req.request.headers.get('Idempotency-Key')).toBe(CLAVE);
      expect(req.request.body).toEqual(CUERPO);
      tick(TIEMPO_ESPERA_REGISTRO_MS);
      expect(req.cancelled).toBeTrue();
      if (intento < 3) {
        tick(250);
      }
    }

    expect(error).toBeInstanceOf(TimeoutError);
  }));

  it('un reintento que sí responde entrega la transferencia', fakeAsync(() => {
    let id: string | undefined;
    api.registrar(1002, CUERPO, CLAVE).subscribe((t) => (id = t.id));

    http.expectOne(URL).flush(null, { status: 503, statusText: 'Service Unavailable' });
    tick(250);
    http.expectOne(URL).flush({ id: 'abc' });

    expect(id).toBe('abc');
  }));

  it('no reintenta los rechazos del servidor (400, 404, 409, 422)', fakeAsync(() => {
    let estado: number | undefined;
    api.registrar(1002, CUERPO, CLAVE).subscribe({ error: (e) => (estado = e.status) });

    http.expectOne(URL).flush({ codigo: 'SALDO_INSUFICIENTE' }, { status: 422, statusText: 'Unprocessable' });
    tick(1_000);

    expect(estado).toBe(422);
  }));

  it('consulta con tamaño y cursor como parámetros', () => {
    api.consultar(1002, 'abc', 10).subscribe();
    const req = http.expectOne((r) => r.url === URL);
    expect(req.request.params.get('tamano')).toBe('10');
    expect(req.request.params.get('cursor')).toBe('abc');
    req.flush({});
  });
});
