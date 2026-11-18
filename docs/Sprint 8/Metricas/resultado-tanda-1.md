# Resultado de ejecución — Tanda T1 de métricas V1

Fecha: 2026-11-18. **Estado: COMPLETA — backend validado localmente; captura deshabilitada.**

Referencias: [plan y contrato §6.1](plan-implementacion-metricas-v1.md), [prompt de ejecución](../../../PROMPT_EJECUTAR_TANDA.md).

## Alcance implementado

Backend de sesiones independientes, ingestión atómica de visitas y búsquedas, esquema Flyway, controles HTTP y ajuste delimitado de autenticación pública. Captura deshabilitada por defecto. No se implementaron React, reportes, panel, sincronización histórica en mutaciones ni limpieza programada; no se desplegó ni habilitó captura en destino.

## Revisión previa

T0 está cerrada documentalmente y §6.1 prevalece sobre los nombres tentativos del plan. Se revalidaron Git limpio, V1–V14, controlador/servicio público, filtro JWT, validadores, seguridad, contratos de error y pruebas relacionadas. Se amplió la inspección a configuración de conexiones y pruebas MySQL porque T1 necesita un pool aislado y transacciones SQL reales.

Se localizó Java 21 en `C:/Users/jlinf/.jdks/ms-21.0.7`, fuera del PATH inicial. Docker Desktop estaba instalado pero detenido; se inició con autorización y se comprobó motor 29.3.1. Las pruebas utilizan contenedores MySQL 8.4 aislados, sin modificar una base de trabajo.

## Cambios realizados

- V15 crea las once tablas de §6.1.G, claves únicas, índices temporales y agregados, comparación binaria y contadores no negativos. Sin FK hacia catálogo o autenticación. Estado inicial de captura apagado y sin fecha inicial.
- Módulo `metrics` con reloj inyectable, configuración validada, cookie HttpOnly independiente, secreto aleatorio de 256 bits, hash SHA-256, recuperación AES-GCM y confirmación antes del conteo. Rotar la clave descarta solamente el bootstrap pendiente incompatible.
- Resolución, confirmación y actividad separadas; corte a 30 minutos, ventana de entrega de cinco minutos y vínculo temporal a predecesora para eventos. La predecesora no autoriza actividad nueva. Renovar actividad extiende vencimiento de recibos; no hay job de limpieza en T1.
- SQL explícito y transacciones `REQUIRES_NEW` mediante `TransactionTemplate` del repositorio. Pool Hikari privado de dos conexiones, sin registrar un segundo bean `DataSource` que sustituya la autoconfiguración JPA/Flyway. Adquisición 250 ms, transacción y espera SQL un segundo, zona UTC y calendario Buenos Aires.
- La validación de producto conserva la disponibilidad real de la ficha pública: producto activo y al menos una variante activa, igual que `PublicProductService.getById`.
- Bloqueo por sesión, recibos con fingerprint, deduplicación por entidad, padres determinados en backend, dimensiones iniciales y aumentos atómicos. Cuotas persistentes; bootstrap limitado por IP de conexión en memoria acotada, sin usar cabeceras de proxy ni persistir IP.
- Búsqueda capturada después de la lectura transaccional existente, usando `totalElements`; fingerprint conserva los parámetros originales. Fallos de captura no revierten resultados. Sin búsqueda adicional ni ejecución dentro del DTO. Normalización separada de la consulta del catálogo.
- Endpoints POST con CSRF, límite real de 4 KiB incluso sin Content-Length, respuestas de dominio, 429/Retry-After y 503; cabeceras de búsqueda incorporadas a CORS. Contadores operativos locales y logs DEBUG sin términos, cookies ni referencias de visitantes.
- Rechazos tipados de credenciales y lista exacta de rutas/métodos donde se permite anonimato. Configuración inválida de clave JWT no se clasifica como token inválido del visitante. Permisos privados y manejo de CSRF conservados.

## Diferencias respecto del plan

No se amplió alcance funcional. La transacción nueva usa `TransactionTemplate` en otro bean en lugar de una anotación: conserva el aislamiento y permite capturar fallos después del rollback. Se eligió `READ_COMMITTED` para las transacciones privadas de métricas después de reproducir un problema de visibilidad bajo concurrencia; las transacciones del catálogo no cambian. Los índices y temporales preparados no equivalen a implementar la limpieza de T3.

## Tests ejecutados

Comandos desde `Backend/spring-starter`, con `JAVA_HOME` apuntando al JDK 21 encontrado:

- `./mvnw.cmd -q -DskipTests compile`: PASS inicial; no acredita pruebas.
- `./mvnw.cmd '-Dtest=Metrics*Test,JwtRequestFilterTest,PublicProductHttpTest' test`, primer intento: 27 tests, 1 fallo, 9 errores, 0 omitidos. Ver incidentes.
- Mismo comando después de correcciones y primeras pruebas HTTP adicionales: 48 tests, 0 fallos, 0 errores, 0 omitidos.
- `./mvnw.cmd test`: PASS, 701 tests, 0 fallos, 0 errores, 0 omitidos; duración 12:50. Ver incidente de cierre de JVM. Después de iniciar esta ejecución se completaron ajustes acotados de métricas/JWT; el comando siguiente recompila y verifica esos cambios finales.
- `./mvnw.cmd '-Dtest=Metrics*Test,JwtRequestFilterTest,PublicProductHttpTest' package`: PASS final, 59 tests, 0 fallos, 0 errores, 0 omitidos, duración 1:04 y `BUILD SUCCESS`. Recompiló el código final, repitió las suites directamente afectadas y generó `target/spring-starter-0.0.1-SNAPSHOT.jar`. Esta ejecución cerró normalmente, sin el incidente de cierre de la suite completa.
- `git diff --check`: PASS; advertencias de conversión LF/CRLF propias del repositorio, sin errores de whitespace.

Los logs completos de esta ejecución local se encuentran en `Backend/spring-starter/target/metrics-focused.log`, `metrics-full-test.log` y `metrics-package.log`; `target` no se incorpora al repositorio. Los informes Surefire se regeneran en cada ejecución. No se ejecutaron pruebas frontend porque T1 no modifica ese código.

### Cobertura implementada

| Grupo | Comportamiento verificado |
| --- | --- |
| Unitarios | Tildes/ñ, espacios Unicode, vacío y límites, fingerprints, ventanas temporales exactas, clave y cuota de bootstrap. |
| HTTP/seguridad | Anónimo y USER, CSRF, cuerpo excesivo, JSON temporal inválido, errores 409/503, cookie sin secreto en cuerpo, captura apagada y no-store; rutas públicas frente a privadas y errores internos. |
| Migración MySQL | Base vacía y upgrade desde V14, catálogo conservado, índice y estado inicial apagado. |
| Sesiones MySQL | Bootstrap recuperado y simultáneo, confirmación concurrente, falta de cookie, corte exacto, predecesora y rotación de clave. |
| Atomicidad/concurrencia MySQL | 100 acciones distintas → 100; 100 reintentos → 1; producto repetido → 1; padre compartido → 1; fallo SQL revierte recibos, cuotas y vistas. |
| Tiempo/cuotas MySQL | Medianoche argentina, ventana agotada, identidad reutilizada, duplicados sin gastar cuota y payload inválido. |
| Búsquedas | Resultado real incluso con página vacía, lectura antes de captura, GET ordinario/consulta fallida sin registro, captura fallida conserva respuesta, reintento con resultado distinto conserva primer conteo. |
| Aislamiento | Bloqueo SQL de sesión provoca timeout y no confirma búsqueda; conexión independiente sostiene el bloqueo de prueba. |

## Incidentes

### INC-T1-01 — Java fuera del PATH y motor Docker detenido

**Contexto / comportamiento afectado:** preparación de compilación y pruebas MySQL.
**Esperado:** Java 21 y daemon accesibles.
**Obtenido:** `java` no reconocido; primero no existía el pipe del motor, luego sandbox rechazó acceso.
**Clasificación:** configuración/infraestructura/entorno.
**Causa:** JDK instalado fuera del PATH y Docker Desktop detenido; acceso al daemon requiere ejecución autorizada.
**Resolución:** `JAVA_HOME` por comando, inicio autorizado de Docker y pruebas con acceso autorizado.
**Código productivo modificado:** no. **Tests modificados:** no. **Configuración/migraciones modificadas:** no.
**Resultado posterior:** PASS para disponibilidad de infraestructura.
**Riesgo:** otro entorno necesita Java 21 y Docker disponibles; no omitir silenciosamente los nuevos tests MySQL.

### INC-T1-02 — Identificador `hour` incompatible con H2

**Contexto / test afectado:** arranque de `PublicProductHttpTest` al aplicar V15.
**Esperado:** esquema nuevo compatible con MySQL y regresión H2 existente.
**Obtenido:** error de sintaxis en `metric_session_hourly.hour`; contexto no cargado.
**Clasificación:** defecto de implementación.
**Causa:** H2 trata `hour` como palabra reservada.
**Resolución:** escapar el identificador en V15, preservando nombre y contrato.
**Código productivo modificado:** no. **Tests modificados:** no. **Configuración/migraciones modificadas:** sí.
**Resultado posterior:** PASS en la repetición de 48 tests.
**Riesgo/aprendizaje:** validar migraciones en ambos motores utilizados por las suites, sin sustituir MySQL por H2 para concurrencia.

### INC-T1-03 — Snapshot anterior al bloqueo de sesión

**Contexto / tests afectados:** concurrencia de visitas y 100 búsquedas distintas.
**Esperado:** cuota visible bajo bloqueo y 100 búsquedas.
**Obtenido:** consulta de cuota sin filas y 99 búsquedas, porque el fallo de captura se aisló del catálogo.
**Clasificación:** defecto de implementación.
**Causa:** en REPEATABLE_READ una lectura previa al bloqueo establecía un snapshot anterior al commit del escritor precedente.
**Resolución:** aislamiento READ_COMMITTED solo en la transacción privada de ingestión; conservar bloqueos, claves y expectativas de tests.
**Código productivo modificado:** sí. **Tests modificados:** no. **Configuración/migraciones modificadas:** sí, configuración transaccional Java.
**Resultado posterior:** PASS en MySQL real; 100 acciones distintas y reintentos producen las cifras esperadas.
**Riesgo/aprendizaje:** unicidad SQL no reemplaza la coherencia de las lecturas dentro de la transacción.

### INC-T1-04 — Permiso del trigger de fallo del test

**Contexto / test afectado:** `rollbackIncludesReceiptQuotaDimensionsAndAggregates`.
**Esperado:** instalar un trigger exclusivamente de prueba para forzar fallo al insertar el agregado.
**Obtenido:** MySQL 1419 por binary logging y usuario sin SUPER.
**Clasificación:** configuración de infraestructura del test.
**Causa:** el contenedor no permitía crear ese trigger con su usuario de prueba.
**Resolución:** opción `--log-bin-trust-function-creators=1` únicamente en ese contenedor; trigger eliminado en `finally`. No se usan triggers productivos para capturar interacciones.
**Código productivo modificado:** no. **Tests modificados:** sí. **Configuración/migraciones modificadas:** solo contenedor de test.
**Resultado posterior:** PASS; el fallo inducido revierte recibos, marcas y cuota, y el reintento posterior cuenta una vez.
**Riesgo/aprendizaje:** no trasladar la configuración del test al entorno productivo.

### INC-T1-05 — Cierre forzado de la JVM de la suite completa

**Contexto / comportamiento afectado:** finalización de `mvnw.cmd test`, después de las 701 pruebas.
**Esperado:** JVM de pruebas cerrada normalmente al terminar.
**Obtenido:** Surefire informó `The exit has elapsed 30 seconds after System.exit(0)` y forzó el cierre del fork. Maven terminó con código 0, `BUILD SUCCESS`, 701 tests y ningún fallo/error/omitido.
**Clasificación:** infraestructura/ciclo de vida del entorno de pruebas.
**Causa:** no confirmada. El log muestra pools de contextos anteriores intentando acceder a contenedores ya detenidos; es una hipótesis de recursos pendientes, no una causa demostrada.
**Resolución:** registrado sin modificar pruebas ajenas ni presentar el cierre como normal. La validación funcional terminó; queda pendiente investigar el cierre de recursos de la suite completa en trabajo separado.
**Código productivo modificado:** no. **Tests modificados:** no. **Configuración/migraciones modificadas:** no.
**Resultado posterior:** PENDIENTE para cierre limpio de la JVM; PASS funcional de la suite con salida Maven 0.
**Riesgo:** demora/terminación forzada al finalizar la suite; no demuestra un defecto funcional ni permite afirmar que el ciclo de vida de los tests está plenamente saneado.

## Tests faltantes y riesgos residuales

- No quedan pruebas obligatorias de T1 sin ejecutar. La suite completa y la repetición específica final no constituyen dos conjuntos disjuntos: no sumar 701 y 59 como pruebas únicas.
- Navegador, dos pestañas reales, Web Locks, extensiones y recepción HTTP perdida real quedan para T2/T5. T1 demuestra commit/reintento en servidor; no certifica transporte desde navegador.
- No se probaron alta carga ni tráfico productivo. El pool acotado puede descartar captura bajo saturación; no promete latencia cero ni protección completa contra bots.
- Limpieza, sincronización de nombres y reportes requieren T3; mantener captura apagada hasta completar las tandas operativas previstas.
- Cookie Secure, origen/proxy, logs de infraestructura y clave de entorno deben comprobarse en destino. Nunca se incorporaron credenciales reales ni se habilitó producción.
- Los contadores operativos son locales al proceso y se reinician al reiniciar; no constituyen un sistema externo de observabilidad.
- Configuración del módulo: `metrics.enabled` (entorno `METRICS_ENABLED`, predeterminado false) y `metrics.bootstrap-key` (`METRICS_BOOTSTRAP_KEY`, Base64 de 32 bytes). La segunda es obligatoria si la propiedad de captura está habilitada. Además debe estar habilitado el estado persistente; T1 no incorpora un procedimiento de activación ni un endpoint para cambiarlo.

## Decisiones pendientes descubiertas

Ninguna decisión funcional nueva. El nivel de aislamiento es una concreción técnica necesaria de la atomicidad acordada, con evidencia de prueba y sin cambiar arquitectura ni contrato.

## Archivos modificados

- Nuevo módulo `Backend/spring-starter/src/main/java/com/ashenox/starter/metrics/` y migración `V15__create_metrics.sql`.
- Controlador público de productos, configuración de seguridad, filtro y utilitario JWT, validador de sesión y enum de errores; nuevas clases `CredentialRejectedException` y `PublicAnonymousRoutes`.
- Nuevas suites `MetricsUnitTest`, `MetricsMySqlTest`, `MetricsMigrationMySqlTest`, `MetricsHttpTest` y `MetricsSearchIntegrationTest`; ampliación de `JwtRequestFilterTest`.
- Este informe y resultado T1 del plan vivo.

## Checklist de cierre

- [x] Migración desde base vacía y V14 ejecutada con MySQL real.
- [x] Concurrencia, deduplicación y rollback comprobados en MySQL.
- [x] Permisos públicos/privados y CSRF comprobados en pruebas específicas.
- [x] Suite completa, verificación final específica y empaquetado registrados.
- [x] Captura deshabilitada; no se inició T2 ni se desplegó.
- [x] Incidentes y límites de validación documentados.

Antes de aprobar T2, revisar contrato de cookie/confirmación, aislamiento transaccional, límites y ajuste acotado de JWT. La validación local no acredita el entorno de destino.
