import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import axe from 'axe-core';
import { AppComponent } from './app.component';
import { routes } from './app.routes';
import { PaginaTransferencias } from './core/modelos';
import { clienteInterceptor } from './core/sesion';

const URL = '/api/v1/cuentas/1002/transferencias';

function pagina(cursor: string | null, desde: number, cantidad: number): PaginaTransferencias {
  return {
    cuenta: { id: 1002, numero: 'XXXX1002', saldoDisponible: 749_000, exentaGmf: false },
    transferencias: Array.from({ length: cantidad }, (_, i) => ({
      id: `t-${desde + i}`,
      cuentaOrigen: 'XXXX1002',
      cuentaDestino: 'XXXX5678',
      bancoDestino: '0013',
      monto: 250_000,
      gmf: 1_000,
      totalDebitado: 251_000,
      descripcion: `Pago ${desde + i}`,
      creadaEn: '2026-12-09T10:15:00-05:00',
    })),
    siguienteCursor: cursor,
  };
}

/** Revisión automática WCAG 2.0/2.1/2.2 A y AA con axe-core. */
async function revisarAccesibilidad(elemento: HTMLElement): Promise<axe.Result[]> {
  const resultado = await axe.run(elemento, {
    runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'] },
  });
  return resultado.violations;
}

function describir(violaciones: axe.Result[]): string {
  return violaciones.map((v) => `${v.id}: ${v.help} (${v.nodes.map((n) => n.target.join(' ')).join(', ')})`).join('\n');
}

describe('Pantalla Transferencias (integración)', () => {
  let fixture: ComponentFixture<AppComponent>;
  let http: HttpTestingController;
  let router: Router;

  async function navegar(url: string): Promise<void> {
    await fixture.ngZone!.run(() => router.navigateByUrl(url));
    fixture.detectChanges();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({
      imports: [AppComponent],
      providers: [
        provideRouter(routes),
        provideHttpClient(withInterceptors([clienteInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    fixture = TestBed.createComponent(AppComponent);
    document.body.appendChild(fixture.nativeElement);
    await navegar('/transferencias');
  });

  afterEach(() => {
    http.verify();
    fixture.nativeElement.remove();
  });

  function responderConsulta(datos: PaginaTransferencias): void {
    const req = http.expectOne((r) => r.url === URL && r.method === 'GET');
    expect(req.request.headers.get('X-Cliente-Id')).toBe('P-1001');
    req.flush(datos);
    fixture.detectChanges();
  }

  const el = (selector: string) => fixture.nativeElement.querySelector(selector) as HTMLElement;

  it('muestra el saldo y la lista, y "Ver más" pide la página siguiente con el cursor', () => {
    responderConsulta(pagina('cursor-1', 0, 10));

    expect(el('.saldo-valor').textContent).toContain('749.000');
    expect(fixture.nativeElement.querySelectorAll('.movimiento').length).toBe(10);

    (el('.boton-secundario') as HTMLButtonElement).click();
    const req = http.expectOne((r) => r.url === URL);
    expect(req.request.params.get('cursor')).toBe('cursor-1');
    req.flush(pagina(null, 10, 3));
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelectorAll('.movimiento').length).toBe(13);
    expect(el('.boton-secundario')).toBeNull();
  });

  it('al ir a otra opción del menú y volver, el formulario sigue como estaba', async () => {
    responderConsulta(pagina(null, 0, 1));
    const cuenta = el('#cuentaDestino') as HTMLInputElement;
    cuenta.value = '7012345678';
    cuenta.dispatchEvent(new Event('input'));

    await navegar('/otra-opcion');
    expect(el('#cuentaDestino')).toBeNull();
    expect(router.url).toBe('/otra-opcion');

    await navegar('/transferencias');
    responderConsulta(pagina(null, 0, 1));

    expect((el('#cuentaDestino') as HTMLInputElement).value).toBe('7012345678');
    expect(router.url).not.toContain('7012345678');
  });

  it('no tiene violaciones WCAG 2.2 AA detectables automáticamente', async () => {
    responderConsulta(pagina('cursor-1', 0, 5));

    const violaciones = await revisarAccesibilidad(fixture.nativeElement);

    expect(violaciones.length).withContext(describir(violaciones)).toBe(0);
  });

  it('tampoco con los errores de validación visibles', async () => {
    responderConsulta(pagina(null, 0, 2));
    (el('button[type=submit]') as HTMLButtonElement).click();
    fixture.detectChanges();

    const violaciones = await revisarAccesibilidad(fixture.nativeElement);

    expect(fixture.nativeElement.querySelectorAll('.error').length).toBe(3);
    expect(violaciones.length).withContext(describir(violaciones)).toBe(0);
  });
});
