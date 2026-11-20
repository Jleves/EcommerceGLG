# Resultado de ejecución · Tanda 3 de Métricas V1

**Fecha** 2026-11-20

**Estado** COMPLETA · validación local con Java 21 y MySQL 8.4

## Cambios realizados

- `GET /api/admin/metrics/summary` devuelve totales, rankings, distribuciones y cobertura, con calendario de Buenos Aires y un período predeterminado de 30 días. Los filtros jerárquicos consultan las rutas guardadas con las visitas, incluso cuando se borraron los nodos.
- Las mutaciones de catálogo sincronizan el nombre estadístico y conservan el último nombre al borrar una categoría o subcategoría. La captura toma bloqueos compartidos antes de usar datos del catálogo.
- La limpieza elimina temporales vencidos cada diez minutos y agregados anteriores al corte de 12 meses a las 03:15 de Buenos Aires. V16 agrega índices para las búsquedas de referencias y la limpieza. El panel corresponde a T4 y la activación de captura en destino corresponde a T5.

## Diferencias respecto del plan

- El mapa original concentraba las consultas en `MetricsRepository`. Se agregaron `MetricsReportQueries` y `MetricsRetentionRepository` para que el reporte y los lotes usen el `DataSource` principal con sus propias reglas transaccionales. La escritura pública sigue usando el pool acotado de T1.
- Se revisó la recuperación del bootstrap porque la limpieza introduce un escritor que puede quitar una sesión mientras llega una resolución. Los dos flujos toman primero el bloqueo de sesión y luego operan sobre el bootstrap. La dimensión se actualiza únicamente si ya existe una observación.
- Con las decisiones confirmadas, `retainedFrom` representa el primer día con cobertura según la política y es `null` antes de la primera captura. El bloqueo compartido en la captura es la coordinación acordada para proteger nombres y rutas.

## Registro técnico de cambios

Las rutas Java de esta sección parten de `Backend/spring-starter/src/main/java/com/ashenox/starter`.

| Tipo y ruta | Símbolos, responsabilidad y dependencias |
| --- | --- |
| Agregado · `metrics/controller/MetricsReportController.java` | `summary` valida el formato de los IDs, delega en `MetricsReportService` y evita cachear el reporte. La regla existente de `/api/admin/**` aplica al nuevo GET. |
| Agregado · `metrics/dto/MetricsSummaryResponse.java` | `MetricsSummaryResponse` y sus registros definen fechas, cobertura, totales, buckets y filas de ranking. El controlador devuelve este DTO sin exponer referencias de sesiones de métricas. |
| Agregado · `metrics/service/MetricsReportService.java` y `MetricsPeriodResolver.java` | `summary` valida la selección histórica y reúne la respuesta en una transacción de lectura `REPEATABLE_READ`. `resolve`, `businessDate` y `retentionCutoff` usan el reloj de métricas y comparten el calendario con la limpieza. |
| Agregado · `metrics/repository/MetricsReportQueries.java` | `captureStartedAt`, `hasCategoryPath` y `querySummary` leen el estado persistido y los agregados con JDBC. Suman totales antes de recortar rankings y validan pertenencia mediante las rutas históricas. Una visita de nivel 2 puede acreditar su ruta cuando el padre se contó otro día. |
| Modificado · `metrics/controller/MetricsErrorHandler.java` y `metrics/service/MetricsException.java` | `invalidReport` devuelve `400 METRICS_INVALID`. El handler incluye el nuevo controlador y responde `503 METRICS_UNAVAILABLE` ante fallos JDBC o de transacción. La cadena de seguridad y el filtro JWT existentes protegen la ruta. |
| Agregado · `metrics/service/MetricsDimensionService.java` | `syncName` y `snapshotBeforeDelete` escriben sobre la dimensión existente con JDBC en la transacción JPA del catálogo. La propagación `MANDATORY` exige esa transacción. El fallo se propaga y produce rollback. |
| Modificado · `catalog/category/service/CategoryServiceImpl.java`, `catalog/subcategory/service/SubcategoryServiceImpl.java` y `catalog/product/service/ProductServiceImpl.java` | Los métodos `update` sincronizan solo renombres. Los `delete` de categoría y subcategoría guardan el nombre final después de las validaciones de dependencias. En el renombre de categoría, `lockById` toma el bloqueo antes de comparar nombres. |
| Modificado · `metrics/repository/MetricsRepository.java` y `metrics/service/MetricsSessionService.java` | `product` y `category` bloquean las filas de catálogo para la captura. La jerarquía se relee con la raíz primero y las subcategorías en orden de ID. `resolveInside` vuelve a validar que existan la sesión y su bootstrap después de bloquear la sesión. |
| Agregado · `metrics/service/MetricsRetentionJob.java` y `metrics/repository/MetricsRetentionRepository.java` | `purgeTemporary` y `purgeAggregates` ejecutan el calendario acordado. Las consultas bloquean filas con `FOR UPDATE SKIP LOCKED`, conservan marcas vigentes, borran hijos antes que sesiones y eliminan dimensiones borradas solo cuando ya no tienen referencias. Cada lote usa su propia transacción `READ_COMMITTED`. |
| Agregado · `Backend/spring-starter/src/main/resources/db/migration/V16__index_metrics_retention.sql` | Siete índices sobre referencias de bootstrap, predecesoras, marcas de entidad y rutas de agregados. La migración no modifica filas. |

El principio de responsabilidad única se aplica al dejar la política de calendario en `MetricsPeriodResolver`, la lectura de agregados en `MetricsReportQueries` y la eliminación de datos en `MetricsRetentionRepository`. La transacción de catálogo coordina el cambio a través de dos operaciones de `MetricsDimensionService`. Un mecanismo asíncrono para sincronizar nombres introduciría una ventana de inconsistencia antes de actualizar el reporte. Solo tendría sentido reconsiderarlo si aparecen requisitos de aislamiento entre bases o tiempos de bloqueo que justifiquen redefinir el contrato de consistencia.

## Volumen del cambio

| Grupo | Agregadas | Eliminadas |
| --- | ---: | ---: |
| Código de aplicación | 659 | 28 |
| Pruebas | 730 | 6 |
| Configuración y migraciones | 7 | 0 |
| Otra documentación | 0 | 0 |

Conteo de cambios de T3, incluidos los archivos nuevos. El informe, su entrada en el documento vivo y la edición preexistente de `PROMPT_EJECUTAR_TANDA.md` quedan fuera de este conteo.

## Tests ejecutados

- `mvnw.cmd -Dtest=Metrics*Test,CategoryServiceTest,ProductServiceTest,JwtRequestFilterTest test` pasó 85 pruebas en la primera corrida dirigida sobre V15.
- El método `MetricsTanda3MySqlTest#explainsSelectiveReportAndMaintenanceLookups` midió el comportamiento del optimizador en V15 sobre 90 días, 40 rutas por día, 3.600 filas por tabla de agregados o marcas de la muestra y 90 bootstraps.
- `mvnw.cmd package` corrió la suite completa en Java 21 con contenedores MySQL 8.4 aislados. Ejecutó 721 pruebas, con una aserción fallida, cero errores y cero omitidas. La aserción del plan de consultas impidió completar ese empaquetado.
- `mvnw.cmd -Dtest=Metrics*Test,CategoryServiceTest,ProductServiceTest,JwtRequestFilterTest package` pasó 89 pruebas con cero fallos, errores u omitidas y generó el JAR ejecutable. Incluye 12 pruebas de T3 con MySQL real. La corrección se revalidó en esta corrida dirigida. Las demás regresiones del backend se verificaron en la corrida completa inicial.

## Tests exitosos

| Grupo | Comprobación |
| --- | --- |
| Unitarios | `MetricsPeriodResolverTest` cubre períodos inclusivos, meses de distinta longitud, año bisiesto, medianoche argentina, rangos inválidos y recorte por cobertura. |
| HTTP y seguridad | `MetricsHttpTest` comprueba respuestas para anónimo, credenciales inválidas, `USER`, `ADMIN` y `SUPER_ADMIN`, errores 400, ceros sin cobertura y directiva `no-store`. La prueba MySQL usa JWT firmados y revoca las sesiones de administración para verificar 401 sin datos del reporte. |
| Reporte MySQL | `MetricsTanda3MySqlTest` cubre posiciones en cero, top 20 y desempates, totales globales independientes de filtros, búsquedas vacías, normalización y límite HTTP de 160/161 unidades UTF-16, diferencia de días al cruzar medianoche y selección por jerarquía histórica. |
| Historia y rollback MySQL | Se comprueban renombres sin visita intermedia, último nombre tras borrado, conservación de jerarquía, desactivación de producto y rollback de la mutación ante un error en la dimensión. Una captura concurrente espera el cambio de nombre y registra el nuevo valor. |
| Limpieza MySQL | Se comprueba el corte exacto de 12 meses, más de un lote de 500 filas, ejecuciones repetidas, dos workers, renovación concurrente, vencimiento de bootstrap, deduplicación posterior y conservación de agregados y dimensiones referenciadas. |
| Migración y regresión | `MetricsMigrationMySqlTest` cubre V14 → V15 → V16 con datos previos. La suite incluye ingestión T1, seguridad JWT/CSRF, catálogo y sus restricciones y concurrencia. |

### Evaluación de índices en MySQL

Las cifras son estimaciones de filas de `EXPLAIN` sobre fixtures sintéticos.

| Consulta de referencia | V15 | V16 |
| --- | --- | --- |
| Ranking de búsquedas, tres días | `PRIMARY`, rango de 120 filas | `PRIMARY`, rango de 120 filas |
| Drilldown de subcategorías | `idx_metric_category_date`, rango de 19 filas | `index_merge` con clave primaria e índice por subcategoría padre, 4 filas |
| Bootstrap por sesión | Escaneo de 90 filas | `idx_metric_bootstrap_session`, una fila |
| Marca por tipo e ID de entidad | Escaneo de índice de 3.600 filas | `idx_metric_seen_entity`, 90 filas |
| Agregado histórico por subcategoría padre | Escaneo de índice de 3.600 filas | `idx_metric_category_parent`, 90 filas |

V16 agrega además índices para referencias por categoría y subcategoría padre de marcas temporales, referencias por tipo e ID de nodo en el agregado y vínculos entre sesiones. Estas búsquedas también parten de columnas que no lideraban las claves de V15.

## Tests fallidos e incidentes

### INC-T3-01 · Acceso local al motor de Docker

- **Contexto y comportamiento afectado** Disponibilidad de MySQL 8.4 mediante Testcontainers.
- **Esperado** El cliente Docker puede abrir la conexión al motor.
- **Obtenido** El motor estaba detenido y, tras iniciarlo, el acceso desde el sandbox devolvía permiso denegado al abrir el pipe de Docker. Java 21 ya estaba instalado fuera del PATH.
- **Clasificación** Configuración e infraestructura local.
- **Causa** Docker Desktop detenido al inicio y permisos restringidos sobre el pipe dentro del sandbox.
- **Resolución** Se inició Docker Desktop con autorización, se corrieron las pruebas con acceso al motor y se apuntó `JAVA_HOME` al JDK 21 por comando.
- **Código productivo, tests, configuración o migraciones modificados** No.
- **Resultado posterior** PASS para disponibilidad del motor y corrida dirigida.
- **Riesgo o aprendizaje** La validación de locks y migraciones depende de que las pruebas se ejecuten con Docker disponible.

### INC-T3-02 · El optimizador eligió otro acceso para el drilldown

- **Contexto y comportamiento afectado** `MetricsTanda3MySqlTest#explainsSelectiveReportAndMaintenanceLookups` comprueba que la consulta por subcategoría use un acceso selectivo.
- **Esperado** La primera versión del test exigía `idx_metric_category_date`, que V15 usó para un rango estimado de 19 filas.
- **Obtenido** Con V16, MySQL eligió `index_merge` entre `idx_metric_category_parent` y la clave primaria y estimó cuatro filas. Falló la aserción del nombre de índice.
- **Clasificación** Defecto del test. El índice concreto no forma parte del contrato.
- **Causa** El índice nuevo dio al optimizador otro acceso selectivo y la aserción estaba atada al plan de V15.
- **Resolución** Medir selectividad por el tipo de acceso y las filas estimadas en la misma muestra.
- **Código productivo, configuración o migraciones modificados** No.
- **Tests modificados** Sí.
- **Resultado posterior** PASS en el empaquetado dirigido. V16 reprodujo el plan selectivo de cuatro filas.
- **Riesgo o aprendizaje** El optimizador puede variar el plan según distribución y estadísticas. Reevaluar con datos del entorno en T5.

### INC-T3-03 · Cierre forzado de la JVM de la suite completa

- **Contexto y comportamiento afectado** Cierre del proceso de Surefire después de contabilizar las pruebas.
- **Esperado** La JVM termina dentro de los 30 segundos de cierre configurados.
- **Obtenido** Surefire forzó el cierre. Ya se había observado el mismo síntoma en T1.
- **Clasificación** Infraestructura de pruebas.
- **Causa** El volcado muestra a `SpringApplicationShutdownHook` esperando `HikariPool.shutdown` y los logs registran conexiones rechazadas por contenedores ya detenidos. La causa raíz de la demora sigue abierta.
- **Resolución** Registrar el resultado de la suite completa y comprobar el empaquetado en una corrida dirigida con contenedores aislados.
- **Código productivo, tests, configuración o migraciones modificados** No.
- **Resultado posterior** PASS para el empaquetado dirigido, con cierre normal. La investigación del cierre de la suite completa queda abierta.
- **Riesgo o aprendizaje** Una corrida de todo el backend puede demorar en liberar recursos de prueba.

## Tests faltantes y riesgos residuales

Los escenarios obligatorios de T3 se ejecutaron entre la suite completa inicial y el empaquetado dirigido final.

- El protocolo de T3 usa datos sintéticos. T5 debe medir latencia, contención y costo de mantenimiento de los nuevos índices con datos y tráfico del entorno objetivo. Un bloqueo de catálogo que agote el timeout de T1 puede ocasionar subregistro.
- Los trabajos se invocaron con reloj controlado para cubrir vencimientos y concurrencia. La ejecución por horario y el monitoreo en el entorno de destino quedan para T5. Las filas bloqueadas que un worker salta pueden limpiarse en una ejecución posterior.
- El panel, su presentación de cantidades y la verificación visual corresponden a T4. El despliegue, la captura activada en destino y la revisión integral de navegador corresponden a T5.

## Decisiones pendientes descubiertas

Ninguna decisión funcional o de arquitectura quedó abierta. Las decisiones sobre `retainedFrom` y bloqueo de captura se confirmaron antes de ejecutar.

## Archivos modificados

El registro técnico enumera los archivos de aplicación y V16. Las pruebas agregadas son `MetricsTanda3MySqlTest.java` y `metrics/service/MetricsPeriodResolverTest.java`. Se ampliaron `MetricsHttpTest.java` y `MetricsMigrationMySqlTest.java` y se adaptó la preparación de `CategoryServiceTest.java` y `ProductServiceTest.java`. La entrada de T3 quedó enlazada desde [el plan de implementación](plan-implementacion-metricas-v1.md#tanda-t3--reportes-dimensiones-históricas-y-conservación).

## Checklist de cierre

- [x] Reportes reproducibles con datos conocidos y permisos comprobados.
- [x] Historia y limpieza verificadas en MySQL real.
- [x] Mutaciones de catálogo verificadas sin regresión e índices evaluados.
- [x] Riesgos y pruebas faltantes registrados.

Antes de aprobar la tanda siguiente, revisar el bloqueo de filas de catálogo, el rollback ante fallos de sincronización y los criterios de vencimiento que protegen las marcas de deduplicación.
