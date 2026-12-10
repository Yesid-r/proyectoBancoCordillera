import { HttpInterceptorFn } from '@angular/common/http';
import { SESION } from '../sesion/sesion';

export const clienteInterceptor: HttpInterceptorFn = (req, next) =>
  req.url.startsWith('/api/') ? next(req.clone({ setHeaders: { 'X-Cliente-Id': SESION.clienteId } })) : next(req);
