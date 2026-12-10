import { HttpInterceptorFn } from '@angular/common/http';

/**
 * Datos de la sesión simulada. En producción el API gateway valida el token y
 * agrega X-Cliente-Id; aquí lo agrega el interceptor para poder probar el corte.
 */
export const SESION = {
  clienteId: 'P-1001',
  cuentaId: 1002,
} as const;

export const clienteInterceptor: HttpInterceptorFn = (req, next) =>
  req.url.startsWith('/api/') ? next(req.clone({ setHeaders: { 'X-Cliente-Id': SESION.clienteId } })) : next(req);
