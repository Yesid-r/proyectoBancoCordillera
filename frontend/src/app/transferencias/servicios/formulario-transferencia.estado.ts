import { Injectable, signal } from '@angular/core';
import { FormControl, FormGroup, Validators } from '@angular/forms';
import { NuevaTransferencia } from '../core/modelos';
import { REGLAS, validarMonto } from '../core/reglas';

export type FormularioTransferencia = FormGroup<{
  cuentaDestino: FormControl<string>;
  bancoDestino: FormControl<string>;
  monto: FormControl<string>;
  descripcion: FormControl<string>;
}>;

/**
 * Estado del formulario Nueva transferencia, en memoria y con un solo ejemplar
 * para toda la aplicación. Por eso, si la persona va a otra opción del menú y
 * vuelve, encuentra el formulario como lo dejó.
 *
 * Política del banco: nada de esto se guarda en localStorage, sessionStorage,
 * IndexedDB, cookies ni en la URL. Al recargar la página el formulario se pierde.
 */
@Injectable({ providedIn: 'root' })
export class FormularioTransferenciaEstado {
  readonly form: FormularioTransferencia = new FormGroup({
    cuentaDestino: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(REGLAS.patronCuentaDestino)],
    }),
    bancoDestino: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    monto: new FormControl('', { nonNullable: true, validators: [Validators.required, validarMonto] }),
    descripcion: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(REGLAS.descripcionMaxima)],
    }),
  });

  /** Hay un registro en curso; mientras tanto no se envía otro. */
  readonly enviando = signal(false);
  /** La persona intentó enviar: desde ahí se muestran todos los errores. */
  readonly intentoEnvio = signal(false);

  private clave: string | null = null;
  private huellaClave: string | null = null;

  /**
   * Idempotency-Key de la intención actual. Se reutiliza mientras los datos no
   * cambien (reintentos automáticos, doble clic o reenvío tras un error de red),
   * y se genera una nueva cuando la persona cambia algún dato.
   */
  claveParaEnviar(cuerpo: NuevaTransferencia): string {
    const huella = JSON.stringify(cuerpo);
    if (this.clave === null || huella !== this.huellaClave) {
      this.clave = crypto.randomUUID();
      this.huellaClave = huella;
    }
    return this.clave;
  }

  cuerpo(): NuevaTransferencia {
    const v = this.form.getRawValue();
    const descripcion = v.descripcion.trim();
    return {
      cuentaDestino: v.cuentaDestino.trim(),
      bancoDestino: v.bancoDestino,
      monto: Number(v.monto.trim()),
      ...(descripcion ? { descripcion } : {}),
    };
  }

  /** Tras un registro exitoso: formulario limpio y la próxima intención lleva clave nueva. */
  reiniciar(): void {
    this.form.reset();
    this.intentoEnvio.set(false);
    this.olvidarClave();
  }

  olvidarClave(): void {
    this.clave = null;
    this.huellaClave = null;
  }
}
