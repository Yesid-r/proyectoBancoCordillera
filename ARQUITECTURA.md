# Arquitectura

Diagramas del corte vertical de transferencias a otras cuentas. Las decisiones que los justifican están en `DECISIONES.md`; las versiones en imagen están en `docs/diagramas/`.

## 1. Vista de componentes

```mermaid
flowchart LR
    persona(["Persona<br/>cliente P-1001"])

    subgraph navegador["Navegador · Angular 19"]
        direction TB
        pagina["TransferenciasPage<br/>saldo y lista con Ver más"]
        formulario["NuevaTransferenciaComponent<br/>formulario, GMF y total"]
        estado["FormularioTransferenciaEstado<br/>estado en memoria e Idempotency-Key por intención"]
        api["TransferenciasApi<br/>registro: 3 s y 2 reintentos<br/>consulta: 5 s, sin reintento"]
        interceptor["clienteInterceptor<br/>X-Cliente-Id"]
        pagina --> formulario
        formulario --> estado
        formulario --> api
        pagina --> api
        api --> interceptor
    end

    gateway["API gateway<br/>proxy de desarrollo en local"]

    subgraph servicio["Servicio de transferencias · Spring Boot 3.5 WebFlux"]
        direction TB
        controlador["TransferenciaController<br/>ManejadorErrores · problem+json"]
        registrar["RegistrarTransferencia"]
        consultar["ConsultarTransferencias"]
        dominio["Dominio<br/>Cuenta.debitar · Gmf"]
        puertos["Puertos<br/>CuentaRepositorio · TransferenciaRepositorio"]
        adaptadores["Adaptadores R2DBC<br/>SQL explícito · pool de 20"]
        controlador --> registrar
        controlador --> consultar
        registrar --> dominio
        registrar --> puertos
        consultar --> puertos
        adaptadores -. implementa .-> puertos
    end

    db[("PostgreSQL 16<br/>cuenta · transferencia<br/>índice cuenta, creada_en, id")]

    persona --> pagina
    interceptor -->|"HTTP /api/v1"| gateway
    gateway --> controlador
    adaptadores -->|"R2DBC, sin bloqueo"| db
```

## 2. Capas y regla de dependencias

Las dependencias del código apuntan hacia el dominio. El dominio no conoce Spring, HTTP ni la base de datos.

```mermaid
flowchart TB
    subgraph infraestructura["infraestructura"]
        web["web<br/>controlador · dto · validacion"]
        persistencia["persistencia<br/>R2dbcCuentaRepositorio · R2dbcTransferenciaRepositorio"]
        config["config<br/>RelojConfig"]
    end

    subgraph aplicacion["aplicacion"]
        casosuso["casosuso<br/>RegistrarTransferencia · ConsultarTransferencias"]
        modelo_app["modelo<br/>SolicitudTransferencia · Cursor · PaginaTransferencias"]
        puertos["puertos<br/>CuentaRepositorio · TransferenciaRepositorio"]
    end

    subgraph dominio["dominio"]
        modelo_dom["modelo<br/>Cuenta · Transferencia · Debito"]
        reglas["reglas<br/>Gmf · ReglasTransferencia · NumeroCuenta"]
    end

    excepciones["excepciones<br/>ReglaNegocioException · CuentaNoEncontradaException<br/>ConflictoIdempotenciaException · SolicitudInvalidaException"]

    web --> casosuso
    persistencia -. implementa .-> puertos
    casosuso --> puertos
    casosuso --> modelo_dom
    modelo_dom --> reglas
    web --> excepciones
    casosuso --> excepciones
    modelo_dom --> excepciones
```

## 3. Secuencia: registrar una transferencia

```mermaid
sequenceDiagram
    autonumber
    actor persona as Persona
    participant ui as Angular
    participant srv as Servicio
    participant db as PostgreSQL

    persona->>ui: Escribe destino, banco, monto y descripción
    ui->>ui: Valida como el servidor y muestra GMF y total
    persona->>ui: Enviar
    ui->>ui: Clave = claveParaEnviar(datos)<br/>botón con aria-disabled mientras envía
    ui->>srv: POST /cuentas/1002/transferencias<br/>X-Cliente-Id, Idempotency-Key
    srv->>srv: Valida formato
    alt datos inválidos
        srv-->>ui: 400 con errores por campo
    end
    srv->>db: BEGIN y SELECT cuenta FOR UPDATE
    alt no existe o no es del cliente
        srv-->>ui: 404
    end
    srv->>db: Buscar transferencia por cliente y clave
    alt la clave ya existe
        alt misma huella
            srv-->>ui: 201 respuesta original<br/>Idempotent-Replayed: true
        else otra huella
            srv-->>ui: 409
        end
    else clave nueva
        srv->>srv: Cuenta.debitar: misma cuenta, límite diario, saldo
        alt regla incumplida
            srv-->>ui: 422 con codigo y campo
        else cumple
            srv->>db: UPDATE cuenta, INSERT transferencia, COMMIT
            srv-->>ui: 201 con totalDebitado y saldoDisponible
        end
    end
    ui->>persona: Error junto al campo, o confirmación y formulario limpio
```

## 4. Secuencia: reintento sin respuesta, sin duplicar

El canal no recibe respuesta en 3 s y reintenta con **la misma** Idempotency-Key. Es la situación que en el incidente del 2 de diciembre terminó en transferencias duplicadas.

```mermaid
sequenceDiagram
    autonumber
    participant ui as Angular
    participant srv as Servicio
    participant db as PostgreSQL

    ui->>srv: POST con clave K, intento 1
    srv->>db: SELECT cuenta FOR UPDATE y débito
    Note over ui: 3 s sin respuesta:<br/>cancela el intento 1
    ui->>srv: POST con clave K, intento 2
    srv->>db: SELECT cuenta FOR UPDATE<br/>espera a que termine el intento 1
    alt el intento 1 alcanzó a confirmar
        srv->>db: Buscar transferencia por clave K
        db-->>srv: Existe, misma huella
        srv-->>ui: 201 respuesta original, sin nuevo débito
    else el intento 1 se revirtió al cancelarse
        srv->>db: Débito e INSERT con clave K, COMMIT
        srv-->>ui: 201
    end
    Note over ui,db: En ambos casos queda una sola transferencia.<br/>Si fallan los 3 intentos, la pantalla dice que reenviar es seguro<br/>y el reenvío conserva la clave K.
```

## 5. Secuencia: dos canales transfieren desde la misma cuenta

```mermaid
sequenceDiagram
    autonumber
    participant web as Canal web
    participant movil as Canal móvil
    participant srv as Servicio
    participant db as PostgreSQL

    par al mismo tiempo
        web->>srv: POST 300.000 desde 2001
    and
        movil->>srv: POST 300.000 desde 2001
    end
    srv->>db: Web: SELECT cuenta 2001 FOR UPDATE
    db-->>srv: Saldo 350.000, fila bloqueada
    srv->>db: Móvil: SELECT cuenta 2001 FOR UPDATE
    Note over db: El móvil espera el bloqueo
    srv->>db: Web: UPDATE saldo a 48.800, INSERT, COMMIT
    srv-->>web: 201
    db-->>srv: Móvil obtiene la fila con saldo 48.800
    srv->>srv: Cuenta.debitar: 301.200 supera 48.800
    srv-->>movil: 422 SALDO_INSUFICIENTE
    Note over db: El saldo nunca queda negativo<br/>y la tabla tiene CHECK saldo >= 0
```

## 6. Secuencia: consulta paginada con cursor

```mermaid
sequenceDiagram
    autonumber
    actor persona as Persona
    participant ui as Angular
    participant srv as Servicio
    participant db as PostgreSQL

    ui->>srv: GET /cuentas/1002/transferencias?tamano=10
    srv->>db: SELECT cuenta, valida que sea del cliente
    srv->>db: SELECT … ORDER BY creada_en DESC, id DESC LIMIT 11
    Note right of db: Index Only Scan, sin count ni OFFSET
    srv-->>ui: cuenta, 10 transferencias, siguienteCursor c1
    ui->>persona: Saldo y lista
    persona->>ui: Ver más transferencias
    ui->>srv: GET …?tamano=10&cursor=c1
    srv->>db: … WHERE (creada_en, id) < posición de c1 LIMIT 11
    srv-->>ui: 10 transferencias más, siguienteCursor c2 o null
    ui->>persona: Anuncia cuántas llegaron y lleva el foco a la primera nueva
```
