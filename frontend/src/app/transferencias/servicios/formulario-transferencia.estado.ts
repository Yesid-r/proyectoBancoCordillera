import { Injectable, signal } from '@angular/core';
import { FormControl, FormGroup, Validators } from '@angular/forms';
import { NuevaTransferencia } from '../../core/modelos/transferencia.modelo';
import { REGLAS, validarMonto } from '../../core/reglas/reglas';

export type FormularioTransferencia = FormGroup<{
  cuentaDestino: FormControl<string>;
  bancoDestino: FormControl<string>;
  monto: FormControl<string>;
  descripcion: FormControl<string>;
}>;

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

  readonly enviando = signal(false);

  readonly intentoEnvio = signal(false);

  private clave: string | null = null;
  private huellaClave: string | null = null;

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
