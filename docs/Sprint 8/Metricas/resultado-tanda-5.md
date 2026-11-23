# Tanda 5 — Verificación integral y preparación operativa

**Estado** PARCIAL · 2026-11-22. Implementación y validación local de métricas terminadas. Dos corridas de empaquetado con pruebas encontraron fallos intermitentes de limpieza de imágenes y el empaquetado general quedó sin validar.

## Cambios realizados

- Se amplió el ejecutor de T2 con un escenario de React → Spring HTTP → MySQL → panel. El ejecutor crea una base descartable, aplica 16 migraciones y vuelve a preparar los datos entre casos.
- Se restauró el apagado por defecto de la captura y se aceptó `METRIC_KEY` como alternativa a `METRICS_BOOTSTRAP_KEY`, según la decisión confirmada.
- Se documentaron el comando de navegador y el procedimiento de operación. La comprobación se hizo con cuentas y datos sintéticos locales.

## Diferencias respecto del plan

- `MetricsBrowserIT` existía desde T2. Se amplió la misma clase y se conservó la prueba anterior. El nuevo `metrics-lifecycle.mjs` ejecuta las condiciones específicas de T5.
- El commit `21d01d0` había dejado `metrics.enabled=true` en la configuración base y usaba `METRIC_KEY`. Se restauró el valor acordado en §6.1 G, se dio precedencia a `METRICS_BOOTSTRAP_KEY` y se conservó el alias cuando la variable principal está ausente.
- Se agregó `MetricsConfigurationTest` para comprobar la configuración que lee Spring desde el recurso real, incluidos errores de arranque con captura habilitada y clave ausente o inválida.
- El catálogo usa páginas de 20 elementos. Se crearon 21 productos auxiliares que coinciden con un término de navegación técnica. P1 y P2 son los únicos que coinciden con `cemento`; los auxiliares se consultan por URL y paginación sin crear búsquedas estadísticas.

## Registro técnico de cambios

| Archivo | Cambio, motivo y dependencias |
| --- | --- |
| `Backend/spring-starter/src/main/resources/application.properties` | **Modificado.** `metrics.enabled` usa `METRICS_ENABLED`, predeterminado `false`. `metrics.bootstrap-key` resuelve primero `METRICS_BOOTSTRAP_KEY` y después `METRIC_KEY`. `MetricsProperties` valida la clave y los servicios de captura consultan además `metric_capture_state.enabled`. |
| `Backend/spring-starter/src/test/java/com/ashenox/starter/metrics/MetricsBrowserIT.java` | **Modificado.** `resetMetrics` aísla los casos en el MySQL de Testcontainers, `runBrowser` ejecuta ambos scripts con límite y preserva el diagnóstico y `reconcilesBrowserMetricsWithMysqlAndAdministrativeReport` concilia los resultados con `assertSnapshot`. `checkpoint` sincroniza el reloj de pruebas y aplica acciones predefinidas sobre la base. Usa Spring HTTP, Flyway, JDBC, las cuentas efímeras y el servicio de subcategorías. El control escucha en loopback, requiere una clave efímera y vive sólo durante el caso. |
| `Backend/spring-starter/src/test/java/com/ashenox/starter/metrics/MetricsConfigurationTest.java` | **Agregado.** `environment` carga la configuración publicada en un contexto aislado con las variables de cada caso. Las tres pruebas cubren apagado y precedencia, alias y rechazo de claves inválidas. |
| `Frontend/react-starter/e2e/metrics-lifecycle.mjs` | **Agregado.** `lifecycle` recorre A, B, E y las cuentas de administración con Playwright. `testTransport` descarta respuestas exitosas después de pasar por Spring o bloquea la cookie de métricas. `rejectedCredentials` y `roleAccess` comprueban autorización y CSRF. `captureUnavailable` controla el apagado y el fallo real SQL. `checkDashboard`, `responsiveDashboard` y `drillDown` verifican el resultado que muestra React, incluidos los dos niveles y el histórico de S2. Depende de Vite, Playwright y del ejecutor Java. |
| `Frontend/react-starter/e2e/README.md` y `docs/Sprint 8/Metricas/plan-implementacion-metricas-v1.md` | **Modificados.** La guía identifica requisitos, comandos y artefactos locales. El plan vivo registra el resultado de T5 junto a la planificación original. |

La responsabilidad única separa la prueba de navegación y presentación en Playwright de la verificación independiente de persistencia en Java. La sustitución de la dependencia `metricsClock` permite comprobar medianoche e inactividad manteniendo el código de producción en su recorrido habitual. La configuración es el único cambio productivo. Las pruebas ejercitan las reglas vigentes de JWT, CSRF y acceso sin agregar rutas Spring ni filtros.

## Volumen del cambio

| Grupo | Líneas agregadas | Líneas eliminadas |
| --- | ---: | ---: |
| Código de aplicación | 0 | 0 |
| Pruebas | 817 | 26 |
| Configuración | 2 | 2 |
| Migraciones | 0 | 0 |
| Documentación, guía y plan vivo | 27 | 1 |
| **Total** | **846** | **29** |

Cómputo contra `21d01d0`. Incluye archivos de prueba agregados y excluye este informe.

## Resultado del escenario numérico

| Momento observado | Sesiones | P1 | P2 | C | S1 | S2 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| A terminó sus búsquedas y visitas | 1 | 1 | 0 | 1 | 1 | 1 |
| B abrió P1 y P2, y visitó C | 2 | 2 | 1 | 2 | 1 | 1 |
| A volvió después de medianoche y abrió otra pestaña | 2 | 2 | 1 | 2 | 1 | 1 |
| A volvió después de 30 minutos sin actividad | 3 | 3 | 1 | 2 | 1 | 1 |
| E visitó P1 con su cuenta, salió, volvió a autenticarse y repitió | 4 | 4 | 1 | 2 | 1 | 1 |

MySQL y el panel coincidieron en tres búsquedas, una sin resultados y dos registros del término `cemento`. El martes 17 de noviembre inició una sesión a las 23:00. El miércoles 18 iniciaron dos a las 00:00 y una a la 01:00. La primera visita de A a P1 quedó en el día 17. El día 18 sumó las otras tres visitas. Al borrar S2 mediante el servicio de catálogo, el panel mantuvo su último nombre y su contador, con la marca de entidad eliminada.

## Tests ejecutados y resultados

| Categoría | Comando o prueba | Comportamiento y resultado |
| --- | --- | --- |
| Configuración | `mvnw.cmd '-Dtest=MetricsBrowserIT,MetricsConfigurationTest' test` | Tres pruebas de configuración pasaron. Se comprobó apagado sin clave, habilitación con ambas formas de configuración y rechazo de clave ausente o inválida. |
| Navegador y MySQL | `mvnw.cmd '-Dtest=MetricsBrowserIT' test`, con `METRICS_BROWSER=edge` | Dos pruebas ejecutadas, cero fallidas y cero omitidas. T2 cubrió recuperación de bootstrap/confirmación, Web Locks ausente y captura pública para los tres roles. T5 concilió el escenario numérico y el panel real con MySQL. |
| Seguridad y autorización | Caso T5 de `MetricsBrowserIT` | Las solicitudes HTTP del navegador con JWT vencido, firma inválida y sesión revocada pasaron en cinco GET públicos y cuatro POST de métricas con CSRF. Los mismos POST sin CSRF devolvieron 403 y los GET de perfil y reporte devolvieron 401. `USER` válido recibió 403 al reporte y la UI volvió a perfil. `ADMIN` y `SUPER_ADMIN` vieron los datos. |
| Concurrencia, red y fallos | Ambos casos de `MetricsBrowserIT` | Las primeras dos pestañas compartieron una sesión. Dos repeticiones concurrentes de un evento devolvieron 204 y el cambio de payload con el mismo ID devolvió 409. Se conservaron un incremento por evento y los tres recibos de búsqueda después del descarte de respuestas tras commit. Los fallos inducidos de cookie y SQL, y el apagado persistente, conservaron catálogo, carrito y generación del enlace de WhatsApp. |
| Regresión backend | `mvnw.cmd test` | Maven terminó con 725 pruebas, cero fallidas, cero errores y cero omitidas. Surefire forzó el cierre de su JVM después de ejecutar las pruebas. Ver INC-T5-04. |
| Empaquetado completo | `mvnw.cmd package` | 725 pruebas, una fallida, cero errores y cero omitidas. Se detuvo en Surefire antes de generar el JAR de esta corrida. |
| Empaquetado dirigido | `mvnw.cmd '-Dtest=Metrics*Test,ProductImageFlowTest' package` | Pasaron las 50 pruebas de métricas. La prueba de imágenes que había fallado pasó y falló otro caso que usa el mismo job de limpieza. Total de 59 pruebas, una fallida, cero errores y cero omitidas. |
| Construcción del artefacto | `mvnw.cmd package '-DskipTests'` | Se generó `Backend/spring-starter/target/spring-starter-0.0.1-SNAPSHOT.jar`. Se verificaron la configuración de métricas empaquetada y las migraciones V15 y V16. Surefire omitió la ejecución por parámetro. |
| Interfaz y regresión frontend | `npm test`, `npm run lint`, `npm run build` | Pasaron 428 pruebas en 46 archivos, lint y build. En Edge se revisaron visualmente las capturas de 360 y 1280 px y se verificaron el ancho, las cifras, las tablas, el foco y la navegación de ambos niveles de la jerarquía. Capturas en `Backend/spring-starter/target/metrics-browser`. |

Las 50 pruebas habituales del módulo de métricas pasaron, incluidas 25 con MySQL real. `MetricsMySqlTest` volvió a demostrar el corte exacto de inactividad, el cruce de medianoche, la deduplicación concurrente y el rollback. `MetricsTanda3MySqlTest` confirmó la conservación de nombres, el corte exacto de 12 meses, la limpieza concurrente y el acceso selectivo de consultas en la muestra. `MetricsMigrationMySqlTest` comprobó el arranque con la captura apagada al migrar desde V14.

## Tests fallidos

- El primer intento dirigido de T5 falló en la aserción de estado de captura. El incidente INC-T5-03 describe la causa y la corrección. Las dos pruebas del recorrido final pasaron.
- La segunda ejecución completa, durante `package`, falló en el reintento de limpieza de una imagen. El empaquetado dirigido repitió el fallo de limpieza en otro caso de la misma clase. El incidente INC-T5-05 registra ambas observaciones.

## Incidentes

### INC-T5-01 — Valor base de captura divergente

- **Contexto y comportamiento afectado** Configuración de arranque del backend incorporada en T4.
- **Esperado** Ambas condiciones de captura inicialmente apagadas y nombre de clave alineado con el contrato.
- **Obtenido** La configuración base ponía la propiedad en `true` y leía `METRIC_KEY`. El singleton de V15 conservaba `FALSE`.
- **Clasificación y causa** Configuración. El commit `21d01d0` introdujo los valores divergentes.
- **Resolución** Restaurar el apagado y usar `METRIC_KEY` como alternativa de compatibilidad, con decisión confirmada antes de editar.
- **Código productivo modificado** No. **Tests modificados** Sí, nueva regresión de arranque. **Configuración modificada** Sí. **Migraciones modificadas** No.
- **Resultado posterior** PASS en `MetricsConfigurationTest`.
- **Riesgo o aprendizaje** Los entornos locales que ya tenían la fila en `TRUE` y sólo usaban el alias deben indicar explícitamente `METRICS_ENABLED=true` para volver a capturar.

### INC-T5-02 — Acceso local a Java y Docker

- **Contexto y comportamiento afectado** Inicio del recorrido real con MySQL.
- **Esperado** Java 21 y acceso al motor Docker.
- **Obtenido** Java estaba fuera del PATH y Docker devolvió permiso denegado al abrir el pipe dentro del sandbox.
- **Clasificación y causa** Infraestructura local. El JDK estaba instalado fuera del PATH y el sandbox restringía el acceso al motor.
- **Resolución** Seleccionar el JDK 21 en `JAVA_HOME` para los comandos de Maven y ejecutar con acceso autorizado al motor. Docker 29.3.1, MySQL 8.4 y Edge estuvieron disponibles.
- **Código productivo, tests, configuración y migraciones modificados** No por este incidente.
- **Resultado posterior** PASS para la línea de base de T2 y el recorrido de navegador de T5.
- **Riesgo o aprendizaje** El recorrido requiere acceso al pipe y un navegador instalado. La ejecución explícita informa un fallo si falta la infraestructura.

### INC-T5-03 — Campo de estado incorrecto en el ejecutor

- **Contexto y comportamiento afectado** Primer recorrido de T5, validación de la respuesta de sesión con el interruptor persistente apagado.
- **Esperado** Una respuesta HTTP 200 que indique captura deshabilitada.
- **Obtenido** Spring respondió 200. La aserción leyó `state` y obtuvo `undefined` donde esperaba `DISABLED`.
- **Clasificación y causa** Defecto del test. El DTO `SessionResolution` y el contrato HTTP usan el campo `status`.
- **Resolución** Comprobar `status: 'DISABLED'` y conservar las comprobaciones de ausencia de cookie y de incrementos.
- **Código productivo modificado** No. **Tests modificados** Sí. **Configuración y migraciones modificadas** No por este incidente.
- **Resultado posterior** PASS en el comando de navegador con dos casos.
- **Riesgo o aprendizaje** El ejecutor debe validar el contrato serializado, además del comportamiento que observa React.

### INC-T5-04 — Cierre forzado de Surefire tras la regresión

- **Contexto y comportamiento afectado** Fin de `mvnw.cmd test` después de ejecutar toda la suite. El mismo síntoma se registró en T3.
- **Esperado** Que la JVM de Surefire cierre dentro de 30 segundos después de `System.exit(0)`.
- **Obtenido** Surefire forzó el cierre en las dos corridas completas. En `test`, Maven emitió `BUILD SUCCESS` con 725 pruebas, sin fallos, errores ni omisiones. En `package` hubo una aserción fallida documentada en INC-T5-05.
- **Clasificación** Infraestructura de pruebas.
- **Causa** El volcado de la JVM muestra a `SpringApplicationShutdownHook` esperando en `HikariPool.shutdown`. Los logs registran conexiones rechazadas al cerrar contextos con MySQL de pruebas. La causa raíz de la demora sigue abierta.
- **Resolución** Registrar el cierre forzado por separado. El comando optativo de navegador cerró normalmente.
- **Código productivo, tests, configuración y migraciones modificados** No por este incidente.
- **Resultado posterior** PASS para las pruebas. PENDIENTE para el cierre normal de la suite habitual.
- **Riesgo o aprendizaje** Las regresiones completas pueden demorar el cierre y requerir revisión del volcado de Surefire aunque Maven informe éxito.

### INC-T5-05 — Fallo intermitente de limpieza de imágenes

- **Contexto y comportamiento afectado** `ProductImageFlowTest.failedDeleteCleanupRetriesWithoutRestoringPhoto` durante `mvnw.cmd package`. La misma clase había pasado sus nueve pruebas en `mvnw.cmd test`.
- **Esperado** Que la ejecución manual de `cleanup.run()` tome la operación recién creada. Debe registrar un intento si el storage rechaza el borrado y eliminar las dos claves si el storage está disponible.
- **Obtenido** En `package`, `failedDeleteCleanupRetriesWithoutRestoringPhoto` esperaba un intento en la línea 92 y leyó cero. Su log muestra una operación distinta completada y una pendiente. En la corrida dirigida ese caso pasó, pero `reorderPrimaryAndDeletePromotesFirstRemaining` encontró ambas claves en el fake de storage en la línea 79, con `processed=0` y una operación pendiente.
- **Clasificación y causa** Fallo intermitente de regresión en el módulo de imágenes. Ambos casos quedaron pendientes tras una primera ejecución manual del job. La causa raíz de la selección de operaciones sigue sin determinarse.
- **Resolución** La reejecución dirigida confirmó las 50 pruebas de métricas y registró el segundo caso de imágenes. Para comprobar la construcción del JAR se empaquetó por separado con `-DskipTests` tras las corridas de pruebas.
- **Código productivo, tests, configuración y migraciones modificados** No por este incidente.
- **Resultado posterior** PASS para métricas y construcción del JAR. FAIL para el empaquetado con pruebas. PENDIENTE para la estabilidad de los casos de imágenes.
- **Riesgo o aprendizaje** La segunda corrida completa no acredita un empaquetado general reproducible. Conviene investigar el momento en que la operación de imágenes queda elegible para el job antes de dar por estable el resultado.

## Preparación operativa

### Habilitar captura en un entorno autorizado

1. Identificar el entorno, responsable, versión de la aplicación y esquema Flyway. Verificar V15 y V16, acceso al panel de los roles previstos y el catálogo con captura apagada. Usar cuentas y datos sintéticos para el recorrido en un entorno de prueba aislado.
2. Mantener `metric_capture_state.enabled=FALSE` mientras se prepara el backend. Configurar `METRICS_ENABLED=true` y una clave independiente de 32 bytes aleatorios codificados en Base64 mediante el gestor de secretos del entorno. Compartir la misma clave entre las instancias que atienden el mismo origen. Reiniciar o publicar las instancias con ambas variables y comprobar que están listas. Si se usaba sólo `METRIC_KEY`, agregar explícitamente `METRICS_ENABLED=true` para habilitar.
3. Consultar el singleton con una cuenta que tenga permisos sobre el esquema correcto y registrar el estado inicial. Habilitarlo en una operación autorizada. El cambio modifica sólo `enabled`.

   ```sql
   SELECT enabled, first_capture_at FROM metric_capture_state WHERE id = 1;
   UPDATE metric_capture_state SET enabled = TRUE WHERE id = 1;
   ```

4. En el entorno de prueba, navegar con un perfil nuevo y comprobar `GLG_METRICS`, confirmación, un inicio y el reporte con su cobertura. En destino, tras el despliegue autorizado, registrar esquema, zona, primera captura, rol del panel, señales del primer ciclo de limpieza y observaciones de actividad real. Usar tráfico normal para observar los agregados productivos.

`first_capture_at` representa en UTC el primer inicio confirmado y se conserva al deshabilitar, reactivar o reiniciar. La zona de agrupación y presentación es `America/Buenos_Aires`. El período efectivo del reporte se recorta según la primera captura y la retención.

### Deshabilitar y recuperar

1. Bajar el interruptor persistente y comprobar la caída de nuevos incrementos después de que terminen las solicitudes en curso. Para una pausa sostenida, dejar `METRICS_ENABLED=false` en las instancias. El panel sigue consultando historia y la limpieza programada conserva su horario.

   ```sql
   UPDATE metric_capture_state SET enabled = FALSE WHERE id = 1;
   SELECT enabled, first_capture_at FROM metric_capture_state WHERE id = 1;
   ```

2. Comprobar catálogo, ficha, carrito y disponibilidad del enlace de presupuesto. Mantener las migraciones y el dato de primera captura. Tras resolver la causa, verificar primero en el entorno aislado y volver a aplicar la secuencia de habilitación. Los eventos no registrados durante un apagado o una caída no se reconstruyen.

### Límites y señales

- La limpieza temporal se ejecuta con demora fija de diez minutos. Los bootstrap vencen a los cinco minutos. Las sesiones dejan de ser reutilizables a los 30 minutos de inactividad y sus registros temporales conservan una ventana de 40 minutos desde la última actividad, sujeta al vencimiento de los recibos.
- La limpieza de agregados corre a las 03:15 de Buenos Aires. Conserva desde el día siguiente a la fecha local de hace 12 meses, inclusive, y elimina dimensiones borradas cuando ya no tienen referencias. Comprobar que cae el volumen anterior al corte y que se mantiene el primer día retenido. Los lotes saltean filas bloqueadas y pueden retomarlas en el siguiente ciclo.
- Seguir por ruta los estados HTTP y `durationMs` de catálogo, captura y reporte. Para un diagnóstico acotado, habilitar DEBUG sólo en `MetricsRepository` y `MetricsSearchService`. Revisar `metrics_duplicate`, `metrics_rejected`, `metrics_write_failed` y `metrics_search_discarded` por instancia. Los totales son locales al proceso y se reinician al reiniciarlo. Usar ruta, estado, latencia y contadores agregados para el seguimiento.
- Observar tamaño aproximado y evolución de `metric_search_daily`, `metric_product_daily`, `metric_category_daily`, `metric_session_hourly` y las tablas temporales. Medir con carga representativa la latencia del catálogo y la frecuencia de fallos de captura. Los datos de diagnóstico deben excluir términos, cookies, identificadores de métricas y credenciales.

## Tests faltantes y riesgos residuales

| Verificación pendiente | Motivo, riesgo y tratamiento |
| --- | --- |
| Empaquetado general reproducible | Ambas corridas de `package` con pruebas se detuvieron en la limpieza de imágenes. Ver INC-T5-05. El riesgo concreto es que el job deje operaciones pendientes en la primera ejecución. Reproducir el problema en el módulo de imágenes y verificar `package` completo tras resolverlo. |
| Operación del entorno de destino | La tanda verificó MySQL descartable y documentó el procedimiento. Tras un despliegue autorizado quedan por comprobar HTTPS, configuración efectiva, latencia, horarios de limpieza y estado de retención en ese entorno. Una diferencia de proxy, permisos, esquema o reloj puede impedir la captura o alterar la cobertura. |
| Carga y crecimiento representativos | La muestra local comprueba atomicidad, concurrencia e índices en escenarios acotados. El costo de limpieza, los bloqueos y el crecimiento de términos distintos bajo tráfico real siguen abiertos. Medir latencia, rechazos, pérdida y tamaños en el entorno autorizado. |
| Matriz de navegadores, dispositivos y almacenamiento | Se ejecutó Edge local con dos anchos y un caso de cookie y Web Locks no disponibles. Quedan los demás motores, dispositivos y extensiones, con riesgo de subregistro según compatibilidad. Verificar en el entorno de prueba los perfiles de uso previstos. |
| Entrega externa de WhatsApp | Se interceptó la navegación para verificar destino y texto sin enviar mensajes. Disponibilidad de WhatsApp y recepción quedan fuera de este recorrido. |

La V1 admite subregistro por bloqueo de cookies, fallos de captura y cierre de pestañas con eventos en tránsito. Las sesiones representan navegaciones de un mismo navegador y origen. La separación entre dispositivos y los límites ante tráfico automatizado siguen siendo los acordados para V1.

## Decisiones pendientes descubiertas

Ninguna a nivel funcional o técnico. El apagado inicial y el alias se resolvieron con la confirmación del responsable.

## Archivos de la tanda

- Backend de configuración y pruebas. `application.properties`, `MetricsBrowserIT.java` y `MetricsConfigurationTest.java`.
- Recorrido de navegador y guía. `Frontend/react-starter/e2e/metrics-lifecycle.mjs` y `Frontend/react-starter/e2e/README.md`.
- Documentación. [Plan vivo](plan-implementacion-metricas-v1.md) y este informe.

## Checklist de cierre

- [x] Escenario numérico demostrado en navegador y MySQL.
- [x] Concurrencia, red, permisos y regresión de catálogo y WhatsApp comprobados.
- [x] Suite habitual y ambas corridas de empaquetado registradas con pruebas ejecutadas, fallos y omisiones.
- [ ] Empaquetado general con pruebas validado de forma reproducible.
- [x] Revisión visual y procedimiento de habilitación, apagado y recuperación documentados.
- [x] Incidentes, verificaciones pendientes y riesgos explícitos.
- [x] Comprobaciones locales y verificaciones posteriores al despliegue identificadas.
