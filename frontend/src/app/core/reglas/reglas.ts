import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/**
 * Reglas de la transferencia, espejo de ReglasTransferencia.java en el servidor.
 * Si cambias una, cambia la otra: el servidor siempre vuelve a validar.
 */
export const REGLAS = {
  montoMinimo: 1_000,
  montoMaximo: 3_000_000,
  descripcionMaxima: 40,
  patronCuentaDestino: /^\d{10,14}$/,
} as const;

export interface Banco {
  codigo: string;
  nombre: string;
}

export const BANCOS: readonly Banco[] = [
  { codigo: '0001', nombre: 'Banco Cordillera' },
  { codigo: '0013', nombre: 'Banco Andino' },
  { codigo: '0023', nombre: 'Banco del Valle Sur' },
  { codigo: '0051', nombre: 'Cooperativa Sabana' },
  { codigo: '0060', nombre: 'Banco Llanero' },
];

export function nombreBanco(codigo: string): string {
  return BANCOS.find((b) => b.codigo === codigo)?.nombre ?? codigo;
}

/** GMF: 4 por cada 1.000 pesos, redondeado al peso más cercano. Igual que Gmf.java. */
export function calcularGmf(monto: number, cuentaExenta: boolean): number {
  return cuentaExenta ? 0 : Math.floor((monto * 4 + 500) / 1000);
}

/** El monto llega como texto del input: solo dígitos y dentro del rango permitido. */
export const validarMonto: ValidatorFn = (control: AbstractControl<string>): ValidationErrors | null => {
  const valor = (control.value ?? '').trim();
  if (valor === '') {
    return null; // lo reporta Validators.required
  }
  if (!/^\d+$/.test(valor)) {
    return { entero: true };
  }
  const monto = Number(valor);
  if (monto < REGLAS.montoMinimo) {
    return { montoMinimo: true };
  }
  if (monto > REGLAS.montoMaximo) {
    return { montoMaximo: true };
  }
  return null;
};

/** Mensajes en el mismo tono que los del servidor. */
const MENSAJES: Record<string, Record<string, string>> = {
  cuentaDestino: {
    required: 'Ingresa la cuenta destino.',
    pattern: 'La cuenta destino debe tener entre 10 y 14 dígitos.',
  },
  bancoDestino: {
    required: 'Selecciona el banco destino.',
  },
  monto: {
    required: 'Ingresa el monto.',
    entero: 'El monto debe ser un número entero, sin puntos ni comas.',
    montoMinimo: 'El monto mínimo es 1.000 pesos.',
    montoMaximo: 'El monto máximo es 3.000.000 pesos.',
  },
  descripcion: {
    maxlength: 'La descripción admite hasta 40 caracteres.',
  },
};

export function mensajeDeError(campo: string, errores: ValidationErrors | null): string | null {
  if (!errores) {
    return null;
  }
  if (typeof errores['servidor'] === 'string') {
    return errores['servidor'];
  }
  const clave = Object.keys(errores)[0];
  return MENSAJES[campo]?.[clave] ?? 'Revisa este campo.';
}
