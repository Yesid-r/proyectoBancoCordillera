import { Component, OnInit, inject, signal } from '@angular/core';
import { FechaPipe, PesosPipe } from '../../../core/formato/formato';
import { CuentaResumen, Transferencia, TransferenciaRegistrada } from '../../../core/modelos/transferencia.modelo';
import { nombreBanco } from '../../../core/reglas/reglas';
import { SESION } from '../../../core/sesion/sesion';
import { NuevaTransferenciaComponent } from '../../componentes/nueva-transferencia/nueva-transferencia.component';
import { TransferenciasApi } from '../../servicios/transferencias.api';

export const TAMANO_PAGINA = 10;

@Component({
  selector: 'app-transferencias',
  imports: [NuevaTransferenciaComponent, PesosPipe, FechaPipe],
  templateUrl: './transferencias.page.html',
  styleUrl: './transferencias.page.css',
})
export class TransferenciasPage implements OnInit {
  private readonly api = inject(TransferenciasApi);

  protected readonly cuenta = signal<CuentaResumen | null>(null);
  protected readonly transferencias = signal<Transferencia[]>([]);
  protected readonly siguienteCursor = signal<string | null>(null);
  protected readonly cargando = signal(false);
  protected readonly errorCarga = signal<string | null>(null);
  protected readonly anuncio = signal('');
  protected readonly nombreBanco = nombreBanco;

  ngOnInit(): void {
    this.cargar(null);
  }

  protected verMas(): void {
    this.cargar(this.siguienteCursor());
  }

  protected reintentar(): void {
    this.cargar(this.cuenta() ? this.siguienteCursor() : null);
  }

  protected alRegistrar(t: TransferenciaRegistrada): void {
    this.cuenta.update((c) => (c ? { ...c, saldoDisponible: t.saldoDisponible } : c));
    const { saldoDisponible: _saldo, ...sinSaldo } = t;
    this.transferencias.update((lista) => [sinSaldo, ...lista.filter((x) => x.id !== t.id)]);
  }

  private cargar(cursor: string | null): void {
    if (this.cargando()) {
      return;
    }
    this.cargando.set(true);
    this.errorCarga.set(null);
    const antes = this.transferencias().length;

    this.api.consultar(SESION.cuentaId, cursor, TAMANO_PAGINA).subscribe({
      next: (pagina) => {
        this.cuenta.set(pagina.cuenta);
        this.transferencias.update((lista) => (cursor ? [...lista, ...pagina.transferencias] : pagina.transferencias));
        this.siguienteCursor.set(pagina.siguienteCursor);
        this.cargando.set(false);
        if (cursor) {
          this.anunciarNuevas(antes, pagina.transferencias.length);
        }
      },
      error: () => {
        this.cargando.set(false);
        this.errorCarga.set('No pudimos cargar tus transferencias. Intenta de nuevo.');
      },
    });
  }

  private anunciarNuevas(indice: number, cantidad: number): void {
    this.anuncio.set(cantidad === 1 ? 'Se cargó 1 transferencia más.' : `Se cargaron ${cantidad} transferencias más.`);
    setTimeout(() => document.getElementById(`movimiento-${indice}`)?.focus());
  }
}
