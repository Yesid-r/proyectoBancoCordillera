# Guía de extensión: agregar la referencia de pago

**Objetivo:** que la persona pueda escribir una **referencia de pago** opcional, de hasta 20 caracteres alfanuméricos (solo letras A-Z y a-z y dígitos 0-9, sin espacios ni tildes), y que se vea en la lista de transferencias.

**Tiempo estimado:** 45 a 60 minutos. **Antes de empezar:** `./pruebas.sh` debe pasar.

## Cómo está organizado el código

Una petición viaja así; cada paso de la guía toca una de estas cajas:

```
Pantalla (Angular)                          Servicio (Spring)
formulario ─► reglas.ts ─► API ──HTTP──►  TransferenciaRequest ─► SolicitudTransferencia ─► RegistrarTransferencia
lista ◄────────────────────────────────── TransferenciaResponse ◄── Transferencia ◄── R2dbcTransferenciaRepositorio ◄── tabla
```

Las rutas del backend empiezan en `backend/src/main/java/co/bancocordillera/transferencias/` y las del frontend en `frontend/src/app/`.

```
backend/…/transferencias/                    frontend/src/app/
├── dominio/                                 ├── core/
│   ├── modelo/        Cuenta, Transferencia │   ├── modelos/       contrato del API
│   └── reglas/        límites, GMF          │   ├── reglas/        reglas espejo del servidor
├── aplicacion/                              │   ├── formato/       pesos y fechas
│   ├── casosuso/      registrar, consultar  │   ├── interceptores/ encabezado del cliente
│   ├── modelo/        solicitud, cursor     │   └── sesion/        cliente y cuenta
│   └── puertos/       interfaces de datos   └── transferencias/
├── excepciones/       todas las excepciones     ├── componentes/   formulario
└── infraestructura/                             ├── paginas/       pantalla
    ├── persistencia/  SQL                       └── servicios/     API y estado del formulario
    └── web/           controlador, dto, validacion
```

## Parte A: servicio (backend)

### A1. Base de datos: `backend/src/main/resources/schema.sql`

Agrega al **final** del archivo:

```sql
ALTER TABLE transferencia ADD COLUMN IF NOT EXISTS referencia_pago VARCHAR(20);
```

> No la agregues dentro del `CREATE TABLE`: en una base que ya existe ese bloque no se vuelve a ejecutar (`IF NOT EXISTS`) y la columna no aparecería.

### A2. La regla: `dominio/reglas/ReglasTransferencia.java`

```java
public static final int REFERENCIA_PAGO_MAXIMA = 20;
public static final String PATRON_REFERENCIA_PAGO = "^[A-Za-z0-9]*$";
```

### A3. El dato del dominio: `dominio/modelo/Transferencia.java`

Agrega `String referenciaPago` justo **después** de `String descripcion`:

```java
String descripcion,
String referenciaPago,
Instant creadaEn,
```

Ahora **el proyecto no compila**, y es lo esperado: el compilador te señala cada lugar donde se crea una `Transferencia`. Los arreglas en A4 y A6.

### A4. La solicitud: `aplicacion/modelo/SolicitudTransferencia.java`

1. Agrega el campo al record: `(String cuentaDestino, String bancoDestino, long monto, String descripcion, String referenciaPago)`.
2. En el constructor compacto, normaliza igual que la descripción:
   ```java
   referenciaPago = (referenciaPago == null || referenciaPago.isBlank()) ? null : referenciaPago.strip();
   ```
3. **Importante:** agrégala a la huella en `huella(...)`, después de la descripción:
   ```java
   descripcion == null ? "" : descripcion,
   referenciaPago == null ? "" : referenciaPago);
   ```
   Si la olvidas, dos peticiones con la misma Idempotency-Key y distinta referencia se tomarían como la misma transferencia y la segunda devolvería la primera en lugar de un 409.

En `aplicacion/casosuso/RegistrarTransferencia.java`, método `registrarNueva`, pasa la referencia al crear la `Transferencia`:

```java
solicitud.descripcion(), solicitud.referenciaPago(), ahora, clienteId, idempotencyKey, huella);
```

### A5. La entrada HTTP: `infraestructura/web/dto/TransferenciaRequest.java`

Agrega el campo después de `descripcion`:

```java
@Size(max = ReglasTransferencia.REFERENCIA_PAGO_MAXIMA,
        message = "La referencia de pago admite hasta 20 caracteres.")
@Pattern(regexp = ReglasTransferencia.PATRON_REFERENCIA_PAGO,
        message = "La referencia de pago solo admite letras y números, sin espacios.")
String referenciaPago) {
```

y pásalo en `aSolicitud()`: `new SolicitudTransferencia(cuentaDestino, bancoDestino, monto, descripcion, referenciaPago)`.

### A6. La persistencia: `infraestructura/persistencia/R2dbcTransferenciaRepositorio.java`

Tres cambios en el mismo archivo:

1. En `COLUMNAS`, agrega `referencia_pago` después de `descripcion`.
2. En `guardar`, agrega la columna y el parámetro al `INSERT` (`…, descripcion, referencia_pago, creada_en, …` y `…, :descripcion, :referencia, :creadaEn, …`). Como es opcional, haz lo mismo que con la descripción:
   ```java
   insert = t.referenciaPago() == null
           ? insert.bindNull("referencia", String.class)
           : insert.bind("referencia", t.referenciaPago());
   ```
3. En `aTransferencia`, lee la columna en la misma posición del constructor:
   ```java
   fila.get("descripcion", String.class),
   fila.get("referencia_pago", String.class),
   ```

### A7. La salida HTTP: `infraestructura/web/dto/TransferenciaResponse.java`

Agrega `String referenciaPago` después de `descripcion` en el record y, en el método `de(...)`, `t.referenciaPago()` después de `t.descripcion()`. Como el GET usa la misma clase, la referencia aparece también en la lista.

### A8. Pruebas del servicio: `backend/src/test/java/co/bancocordillera/transferencias/TransferenciasApiTest.java`

El método auxiliar `cuerpo(...)` arma el JSON; para estas pruebas crea el `Map` directamente. Agrega:

1. **Se guarda y se ve en la lista:** POST con `"referenciaPago": "FAC2026001"` → 201 con `$.referenciaPago` igual a `FAC2026001`; luego el GET trae ese valor en `transferencias[0].referenciaPago`.
2. **Formato inválido → 400:** `"FAC 2026"` (tiene un espacio) y `"A".repeat(21)` responden 400 con `errores[0].campo` igual a `referenciaPago`.
3. **Sin referencia sigue funcionando:** las pruebas existentes pasan sin cambios.
4. **Idempotencia:** la misma Idempotency-Key con otra referencia responde 409.

Corre `cd backend && ./mvnw test`.

## Parte B: pantalla (frontend)

### B1. El contrato: `core/modelos/transferencia.modelo.ts`

```ts
// en NuevaTransferencia
referenciaPago?: string;
// en Transferencia
referenciaPago?: string | null;
```

### B2. Las reglas espejo: `core/reglas/reglas.ts`

En `REGLAS`:

```ts
referenciaPagoMaxima: 20,
patronReferenciaPago: /^[A-Za-z0-9]*$/,
```

En `MENSAJES`, con **el mismo texto** que el servidor (A5):

```ts
referenciaPago: {
  pattern: 'La referencia de pago solo admite letras y números, sin espacios.',
  maxlength: 'La referencia de pago admite hasta 20 caracteres.',
},
```

### B3. El control del formulario: `transferencias/servicios/formulario-transferencia.estado.ts`

1. En el tipo `FormularioTransferencia` agrega `referenciaPago: FormControl<string>;`.
2. En el `FormGroup`:
   ```ts
   referenciaPago: new FormControl('', {
     nonNullable: true,
     validators: [Validators.maxLength(REGLAS.referenciaPagoMaxima), Validators.pattern(REGLAS.patronReferenciaPago)],
   }),
   ```
3. En `cuerpo()`, envíala solo si tiene texto, igual que la descripción:
   ```ts
   const referenciaPago = v.referenciaPago.trim();
   // …y en el objeto que se devuelve:
   ...(referenciaPago ? { referenciaPago } : {}),
   ```

### B4. El componente: `transferencias/componentes/nueva-transferencia/nueva-transferencia.component.ts`

1. En el tipo `Campo` agrega `| 'referenciaPago'`.
2. En `CAMPOS` agrega `{ campo: 'referenciaPago', etiqueta: 'Referencia de pago' }` después de la descripción. Esto la incluye en el resumen de errores.

### B5. El campo en pantalla: `transferencias/componentes/nueva-transferencia/nueva-transferencia.component.html`

Copia el bloque `<div class="campo" …>` de la **descripción** y pégalo debajo. En la copia, cambia `descripcion` por `referenciaPago` en **todos** los lugares: `for`, `id`, `formControlName`, `invalido(…)`, `describirCon(…)`, `mensaje(…)` y los `id` de ayuda y error. Ajusta los textos:

```html
<label for="referenciaPago">Referencia de pago <span class="opcional">(opcional)</span></label>
<p id="referenciaPago-ayuda" class="ayuda">Hasta 20 letras o números, sin espacios. Por ejemplo, el número de factura.</p>
<input id="referenciaPago" type="text" autocomplete="off" maxlength="20" formControlName="referenciaPago" … />
```

> Accesibilidad: no quites el `<label>`, la ayuda ni el `aria-describedby`. La prueba de axe (B7) falla si falta la etiqueta.

### B6. Visible en la lista: `transferencias/paginas/transferencias/transferencias.page.html`

Dentro de `<div class="movimiento-principal">`, debajo de la descripción:

```html
@if (t.referenciaPago) {
  <p class="movimiento-referencia">Referencia: {{ t.referenciaPago }}</p>
}
```

y en `transferencias/paginas/transferencias/transferencias.page.css`:

```css
.movimiento-referencia {
  font-size: var(--texto-pequeno);
  color: var(--texto-secundario);
}
```

### B7. Pruebas de la pantalla

- `core/reglas/reglas.spec.ts`: el patrón acepta `FAC2026001` y rechaza `FAC 2026` y `FAC-1`.
- `transferencias/componentes/nueva-transferencia/nueva-transferencia.component.spec.ts`: en la prueba del doble clic, escribe una referencia y comprueba que viaja en `request.body`; agrega una prueba en la que `FAC 2026` muestra el error en `#referenciaPago-error`.
- `app.spec.ts`: agrega `referenciaPago: 'FAC2026001'` a una transferencia de `pagina(…)` y comprueba que el texto aparece en la lista. Las pruebas de axe deben seguir sin violaciones.

Corre `cd frontend && npm run test:ci`.

## Parte C: cierre

1. `./pruebas.sh` pasa completo.
2. Prueba manual: levanta todo (ver `README.md`), crea una transferencia con referencia y otra sin ella, y comprueba que la lista muestra la primera con su referencia y la segunda sin la línea.
3. Actualiza `README.md` (ejemplo del POST) y agrega una entrada en `DECISIONES.md`.
4. Un commit por parte, por ejemplo `feat(backend): referencia de pago opcional` y `feat(frontend): referencia de pago en formulario y lista`.

## Lista de verificación

- [ ] La columna se agregó con `ALTER TABLE … IF NOT EXISTS`, no dentro del `CREATE TABLE`.
- [ ] La referencia forma parte de la huella de idempotencia (A4).
- [ ] Los mensajes de error son idénticos en `TransferenciaRequest.java` y `reglas.ts`.
- [ ] Es opcional en ambas capas: sin referencia todo funciona igual.
- [ ] La referencia es un dato de la transferencia: no se escribe en logs ni se guarda en el navegador (localStorage, sessionStorage, cookies) ni en la URL.
- [ ] Las pruebas nuevas y las existentes pasan, incluida la de axe.

## Problemas frecuentes

| Síntoma | Causa probable |
|---|---|
| `column "referencia_pago" does not exist` | Pusiste la columna dentro del `CREATE TABLE` (ver A1). |
| La referencia llega vacía al servidor | Falta en `cuerpo()` (B3) o en `aSolicitud()` (A5). |
| El GET devuelve otros datos corridos o falla al leer | El orden de los argumentos en `aTransferencia` no coincide con el del record (A6.3). |
| La misma clave con otra referencia devuelve 201 en lugar de 409 | Falta la referencia en la huella (A4.3). |
| La prueba de axe falla con «Form elements must have labels» | El `for` del `<label>` no coincide con el `id` del `<input>` (B5). |
