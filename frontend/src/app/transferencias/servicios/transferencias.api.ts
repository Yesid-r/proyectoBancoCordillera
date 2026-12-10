import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, TimeoutError, defer, retry, throwError, timeout, timer } from 'rxjs';
import { NuevaTransferencia, PaginaTransferencias, TransferenciaRegistrada } from '../../core/modelos/transferencia.modelo';

export const TIEMPO_ESPERA_REGISTRO_MS = 3_000;
export const REINTENTOS_REGISTRO = 2;
export const TIEMPO_ESPERA_CONSULTA_MS = 5_000;

export function esReintentable(error: unknown): boolean {
  return (
    error instanceof TimeoutError ||
    (error instanceof HttpErrorResponse && (error.status === 0 || error.status === 503))
  );
}

@Injectable({ providedIn: 'root' })
export class TransferenciasApi {
  private readonly http = inject(HttpClient);

  registrar(cuentaId: number, cuerpo: NuevaTransferencia, idempotencyKey: string): Observable<TransferenciaRegistrada> {
    return defer(() =>
      this.http.post<TransferenciaRegistrada>(`/api/v1/cuentas/${cuentaId}/transferencias`, cuerpo, {
        headers: { 'Idempotency-Key': idempotencyKey },
      }),
    ).pipe(

      timeout(TIEMPO_ESPERA_REGISTRO_MS),
      retry({
        count: REINTENTOS_REGISTRO,
        delay: (error) => (esReintentable(error) ? timer(250) : throwError(() => error)),
      }),
    );
  }

  consultar(cuentaId: number, cursor: string | null, tamano: number): Observable<PaginaTransferencias> {
    let params = new HttpParams().set('tamano', tamano);
    if (cursor) {
      params = params.set('cursor', cursor);
    }
    return this.http
      .get<PaginaTransferencias>(`/api/v1/cuentas/${cuentaId}/transferencias`, { params })
      .pipe(timeout(TIEMPO_ESPERA_CONSULTA_MS));
  }
}
