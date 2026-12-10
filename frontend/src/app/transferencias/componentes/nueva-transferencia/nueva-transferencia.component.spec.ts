import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { formatearPesos } from '../../../core/formato/formato';
import { CuentaResumen } from '../../../core/modelos/transferencia.modelo';
import { FormularioTransferenciaEstado } from '../../servicios/formulario-transferencia.estado';
import { NuevaTransferenciaComponent } from './nueva-transferencia.component';

const URL = '/api/v1/cuentas/1002/transferencias';
const CUENTA: CuentaResumen = { id: 1002, numero: 'XXXX1002', saldoDisponible: 1_000_000, exentaGmf: false };

describe('NuevaTransferenciaComponent', () => {
  let fixture: ComponentFixture<NuevaTransferenciaComponent>;
  let http: HttpTestingController;
  let estado: FormularioTransferenciaEstado;

  function crear(cuenta: CuentaResumen = CUENTA): void {
    fixture = TestBed.createComponent(NuevaTransferenciaComponent);
    fixture.componentRef.setInput('cuenta', cuenta);
    fixture.detectChanges();
  }

  function escribir(id: string, valor: string): void {
    const el = fixture.nativeElement.querySelector(`#${id}`) as HTMLInputElement | HTMLSelectElement;
    el.value = valor;
    el.dispatchEvent(new Event(el instanceof HTMLSelectElement ? 'change' : 'input'));
    fixture.detectChanges();
  }

  function llenarValido(): void {
    escribir('cuentaDestino', '7012345678');
    escribir('bancoDestino', '0013');
    escribir('monto', '250000');
    escribir('descripcion', 'Arriendo diciembre');
  }

  function enviar(): void {
    (fixture.nativeElement.querySelector('button[type=submit]') as HTMLButtonElement).click();
    fixture.detectChanges();
  }

  const texto = (selector: string) =>
    (fixture.nativeElement.querySelector(selector) as HTMLElement | null)?.textContent?.trim() ?? '';

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [NuevaTransferenciaComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    estado = TestBed.inject(FormularioTransferenciaEstado);
  });

  afterEach(() => http.verify());

  it('muestra el GMF y el total a debitar antes de enviar', () => {
    crear();
    escribir('monto', '250000');

    expect(texto('[data-prueba=total]')).toBe(formatearPesos(251_000));
    expect(texto('#resumen-cobro')).toContain(formatearPesos(1_000));
  });

  it('en una cuenta exenta el total es igual al monto', () => {
    crear({ ...CUENTA, exentaGmf: true });
    escribir('monto', '250000');

    expect(texto('[data-prueba=total]')).toBe(formatearPesos(250_000));
    expect(texto('#resumen-cobro')).toContain('Cuenta exenta');
  });

  it('un doble clic en Enviar genera una sola petición', () => {
    crear();
    llenarValido();

    enviar();
    enviar();

    const peticiones = http.match(URL);
    expect(peticiones.length).toBe(1);
    expect(peticiones[0].request.headers.get('Idempotency-Key')).toMatch(/^[0-9a-f-]{36}$/);
    expect(peticiones[0].request.body).toEqual({
      cuentaDestino: '7012345678',
      bancoDestino: '0013',
      monto: 250_000,
      descripcion: 'Arriendo diciembre',
    });
    peticiones[0].flush({});
  });

  it('con datos inválidos no envía y lleva el foco al resumen de errores', fakeAsync(() => {
    crear();
    escribir('monto', '500');

    enviar();
    tick();

    http.expectNone(URL);
    const resumen = fixture.nativeElement.querySelector('.resumen-errores') as HTMLElement;
    expect(resumen).not.toBeNull();
    expect(document.activeElement).toBe(resumen);
    expect(resumen.querySelectorAll('li').length).toBe(3);
    expect(texto('#monto-error')).toBe('El monto mínimo es 1.000 pesos.');
    const monto = fixture.nativeElement.querySelector('#monto') as HTMLInputElement;
    expect(monto.getAttribute('aria-invalid')).toBe('true');
    expect(monto.getAttribute('aria-describedby')).toBe('monto-ayuda monto-error');
  }));

  it('muestra los errores del servidor junto al campo que corresponde', fakeAsync(() => {
    crear();
    llenarValido();
    enviar();

    http.expectOne(URL).flush(
      {
        status: 422,
        codigo: 'SALDO_INSUFICIENTE',
        errores: [{ campo: 'monto', mensaje: 'El saldo disponible no cubre el monto más el GMF.' }],
      },
      { status: 422, statusText: 'Unprocessable Entity' },
    );
    fixture.detectChanges();
    tick();

    expect(texto('#monto-error')).toBe('El saldo disponible no cubre el monto más el GMF.');
    expect(fixture.nativeElement.querySelector('#monto').getAttribute('aria-invalid')).toBe('true');
  }));

  it('tras un registro exitoso confirma, limpia el formulario y usa una clave nueva para la siguiente', () => {
    crear();
    llenarValido();
    enviar();
    const primera = http.expectOne(URL);
    const clave1 = primera.request.headers.get('Idempotency-Key');
    primera.flush({
      id: '1', cuentaOrigen: 'XXXX1002', cuentaDestino: 'XXXX5678', bancoDestino: '0013', monto: 250_000,
      gmf: 1_000, totalDebitado: 251_000, saldoDisponible: 749_000, creadaEn: '2026-12-09T10:15:00-05:00',
    });
    fixture.detectChanges();

    expect(texto('[role=status]')).toContain('Transferencia enviada');
    expect(estado.form.getRawValue().monto).toBe('');

    llenarValido();
    enviar();
    const segunda = http.expectOne(URL);
    expect(segunda.request.headers.get('Idempotency-Key')).not.toBe(clave1);
    segunda.flush({});
  });

  it('reenviar los mismos datos tras un fallo de red usa la misma Idempotency-Key', () => {
    const cuerpo = { cuentaDestino: '7012345678', bancoDestino: '0013', monto: 250_000 };
    const clave = estado.claveParaEnviar(cuerpo);

    expect(estado.claveParaEnviar({ ...cuerpo })).toBe(clave);
    expect(estado.claveParaEnviar({ ...cuerpo, monto: 260_000 })).not.toBe(clave);
  });

  it('conserva el formulario si el componente se destruye y se vuelve a crear, sin usar almacenamiento del navegador', () => {
    const setItemLocal = spyOn(localStorage, 'setItem').and.callThrough();
    const setItemSesion = spyOn(sessionStorage, 'setItem').and.callThrough();
    crear();
    escribir('cuentaDestino', '7012345678');
    escribir('monto', '120000');
    fixture.destroy();

    crear();

    expect((fixture.nativeElement.querySelector('#cuentaDestino') as HTMLInputElement).value).toBe('7012345678');
    expect((fixture.nativeElement.querySelector('#monto') as HTMLInputElement).value).toBe('120000');
    expect(setItemLocal).not.toHaveBeenCalled();
    expect(setItemSesion).not.toHaveBeenCalled();
    expect(document.cookie).toBe('');
  });
});
