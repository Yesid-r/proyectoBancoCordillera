/** Contrato del API de transferencias (ver README del repositorio). */

export interface NuevaTransferencia {
  cuentaDestino: string;
  bancoDestino: string;
  monto: number;
  descripcion?: string;
}

export interface Transferencia {
  id: string;
  cuentaOrigen: string;
  cuentaDestino: string;
  bancoDestino: string;
  monto: number;
  gmf: number;
  totalDebitado: number;
  descripcion?: string | null;
  creadaEn: string;
}

export interface TransferenciaRegistrada extends Transferencia {
  saldoDisponible: number;
}

export interface CuentaResumen {
  id: number;
  numero: string;
  saldoDisponible: number;
  exentaGmf: boolean;
}

export interface PaginaTransferencias {
  cuenta: CuentaResumen;
  transferencias: Transferencia[];
  siguienteCursor: string | null;
}

/** Error RFC 9457 que devuelve el servidor. */
export interface Problema {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  codigo?: string;
  errores?: { campo: string; mensaje: string }[];
}
