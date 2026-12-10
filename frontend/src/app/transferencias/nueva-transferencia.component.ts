import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  DestroyRef,
  ElementRef,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ReactiveFormsModule } from '@angular/forms';
import { TimeoutError, finalize } from 'rxjs';
import { formatearPesos, PesosPipe } from '../core/formato';
import { CuentaResumen, Problema, TransferenciaRegistrada } from '../core/modelos';
import { BANCOS, calcularGmf, mensajeDeError, nombreBanco, REGLAS } from '../core/reglas';
import { FormularioTransferenciaEstado } from './formulario-transferencia.estado';
import { TransferenciasApi } from './transferencias.api';

type Campo = 'cuentaDestino' | 'bancoDestino' | 'monto' | 'descripcion';

const CAMPOS: readonly { campo: Campo; etiqueta: string }[] = [
  { campo: 'cuentaDestino', etiqueta: 'Cuenta destino' },
  { campo: 'bancoDestino', etiqueta: 'Banco' },
  { campo: 'monto', etiqueta: 'Monto' },
  { campo: 'descripcion', etiqueta: 'Descripción' },
];

@Component({
  selector: 'app-nueva-transferencia',
  imports: [ReactiveFormsModule, PesosPipe],
  templateUrl: './nueva-transferencia.component.html',
  styleUrl: './nueva-transferencia.component.css',
})
export class NuevaTransferenciaComponent {
  readonly cuenta = input.required<CuentaResumen>();
  readonly registrada = output<TransferenciaRegistrada>();

  private readonly api = inject(TransferenciasApi);
  protected readonly estado = inject(FormularioTransferenciaEstado);
  protected readonly form = this.estado.form;
  protected readonly bancos = BANCOS;
  protected readonly reglas = REGLAS;

  protected readonly errorGeneral = signal<string | null>(null);
  protected readonly confirmacion = signal<string | null>(null);
  protected readonly resumenVisible = signal(false);

  private readonly resumen = viewChild<ElementRef<HTMLElement>>('resumenErrores');
  private destruido = false;

  /** Valor del formulario como señal, para recalcular GMF, total y errores en la vista. */
  private readonly valores = toSignal(this.form.valueChanges, { initialValue: this.form.getRawValue() });
  private readonly estadoForm = toSignal(this.form.statusChanges, { initialValue: this.form.status });

  /** Monto válido, o null si todavía no se puede calcular el cobro. */
  protected readonly montoValido = computed(() => {
    this.valores();
    const control = this.form.controls.monto;
    return control.valid ? Number(control.value) : null;
  });

  protected readonly gmf = computed(() => {
    const monto = this.montoValido();
    return monto === null ? null : calcularGmf(monto, this.cuenta().exentaGmf);
  });

  protected readonly total = computed(() => {
    const monto = this.montoValido();
    const gmf = this.gmf();
    return monto === null || gmf === null ? null : monto + gmf;
  });

  protected readonly largoDescripcion = computed(() => (this.valores().descripcion ?? '').length);

  protected readonly erroresResumen = computed(() => {
    this.valores();
    this.estadoForm();
    return CAMPOS.flatMap(({ campo, etiqueta }) => {
      const mensaje = mensajeDeError(campo, this.form.controls[campo].errors);
      return mensaje ? [{ campo, etiqueta, mensaje }] : [];
    });
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destruido = true));
  }

  protected invalido(campo: Campo): boolean {
    const control = this.form.controls[campo];
    return control.invalid && (control.touched || this.estado.intentoEnvio());
  }

  protected mensaje(campo: Campo): string | null {
    return this.invalido(campo) ? mensajeDeError(campo, this.form.controls[campo].errors) : null;
  }

  /** aria-describedby: la ayuda del campo y, si lo hay, su error. */
  protected describirCon(campo: Campo, conAyuda = true): string | null {
    const ids = [conAyuda ? `${campo}-ayuda` : null, this.invalido(campo) ? `${campo}-error` : null].filter(Boolean);
    return ids.length ? ids.join(' ') : null;
  }

  protected irAlCampo(evento: Event, campo: Campo): void {
    evento.preventDefault();
    document.getElementById(campo)?.focus();
  }

  protected enviar(): void {
    // Un doble clic o Enter repetido no envía otra petición mientras la primera está en curso.
    if (this.estado.enviando()) {
      return;
    }
    this.errorGeneral.set(null);
    this.confirmacion.set(null);
    this.estado.intentoEnvio.set(true);
    this.form.markAllAsTouched();

    if (this.form.invalid) {
      this.mostrarResumen();
      return;
    }
    this.resumenVisible.set(false);

    const cuerpo = this.estado.cuerpo();
    const clave = this.estado.claveParaEnviar(cuerpo);
    this.estado.enviando.set(true);

    this.api
      .registrar(this.cuenta().id, cuerpo, clave)
      .pipe(finalize(() => this.estado.enviando.set(false)))
      .subscribe({
        next: (registrada) => this.alRegistrar(registrada),
        error: (error) => this.alFallar(error),
      });
  }

  private alRegistrar(t: TransferenciaRegistrada): void {
    this.estado.reiniciar();
    if (this.destruido) {
      return;
    }
    this.confirmacion.set(
      `Transferencia enviada: ${formatearPesos(t.monto)} a ${nombreBanco(t.bancoDestino)} ${t.cuentaDestino}. ` +
        `Total debitado ${formatearPesos(t.totalDebitado)}. Saldo disponible ${formatearPesos(t.saldoDisponible)}.`,
    );
    this.registrada.emit(t);
  }

  private alFallar(error: unknown): void {
    if (this.destruido) {
      return;
    }
    if (error instanceof TimeoutError || (error instanceof HttpErrorResponse && [0, 503].includes(error.status))) {
      // No sabemos si el servidor la registró. Se conserva la clave: reenviar no cobra dos veces.
      this.errorGeneral.set(
        'No recibimos la confirmación del banco y no sabemos si la transferencia se registró. ' +
          'Vuelve a enviarla sin cambiar los datos: si ya se había registrado, no se cobrará dos veces.',
      );
      return;
    }
    if (!(error instanceof HttpErrorResponse)) {
      this.errorGeneral.set('No pudimos completar la transferencia. Intenta de nuevo.');
      return;
    }

    const problema = (error.error ?? {}) as Problema;
    if (error.status === 409) {
      this.estado.olvidarClave();
    }
    const sinCampo = this.aplicarErroresDeCampo(problema);
    if (sinCampo.length > 0 || !problema.errores?.length) {
      this.errorGeneral.set(sinCampo[0] ?? problema.detail ?? 'No pudimos completar la transferencia. Intenta de nuevo.');
    }
    if (this.erroresResumen().length > 0) {
      this.mostrarResumen();
    }
  }

  /** Pone cada error del servidor junto a su campo; devuelve los que no corresponden a un campo. */
  private aplicarErroresDeCampo(problema: Problema): string[] {
    const sinCampo: string[] = [];
    for (const { campo, mensaje } of problema.errores ?? []) {
      const control = this.form.get(campo);
      if (control) {
        control.setErrors({ ...(control.errors ?? {}), servidor: mensaje });
        control.markAsTouched();
      } else {
        sinCampo.push(mensaje);
      }
    }
    return sinCampo;
  }

  private mostrarResumen(): void {
    this.resumenVisible.set(true);
    // Esperar a que el resumen esté en el DOM para llevar el foco a él.
    setTimeout(() => this.resumen()?.nativeElement.focus());
  }
}
