import { FormControl } from '@angular/forms';
import { calcularGmf, mensajeDeError, validarMonto } from './reglas';

describe('reglas de la transferencia (espejo del servidor)', () => {
  it('calcula el GMF de 4 por mil redondeado al peso más cercano, igual que GmfTest.java', () => {
    expect(calcularGmf(250_000, false)).toBe(1_000);
    expect(calcularGmf(1_000, false)).toBe(4);
    expect(calcularGmf(3_000_000, false)).toBe(12_000);
    expect(calcularGmf(1_125, false)).toBe(5);
    expect(calcularGmf(1_124, false)).toBe(4);
  });

  it('no cobra GMF a cuentas exentas', () => {
    expect(calcularGmf(250_000, true)).toBe(0);
  });

  it('valida el monto como entero entre 1.000 y 3.000.000', () => {
    const validar = (v: string) => validarMonto(new FormControl(v, { nonNullable: true }));
    expect(validar('')).toBeNull();
    expect(validar('1000')).toBeNull();
    expect(validar('3000000')).toBeNull();
    expect(validar('999')).toEqual({ montoMinimo: true });
    expect(validar('3000001')).toEqual({ montoMaximo: true });
    expect(validar('2500.5')).toEqual({ entero: true });
    expect(validar('250.000')).toEqual({ entero: true });
    expect(validar('-5000')).toEqual({ entero: true });
  });

  it('prefiere el mensaje del servidor sobre el del cliente', () => {
    expect(mensajeDeError('monto', { servidor: 'El saldo no alcanza.', required: true })).toBe('El saldo no alcanza.');
    expect(mensajeDeError('monto', { montoMinimo: true })).toBe('El monto mínimo es 1.000 pesos.');
    expect(mensajeDeError('monto', null)).toBeNull();
  });
});
