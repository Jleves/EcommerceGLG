# Sprint 9 · Resultado de la tanda 1 de Combos

**Estado** · COMPLETA. Verificada localmente el 23 de noviembre de 2026.

## Cambios realizados

La API administrativa permite crear borradores, consultarlos individualmente o por página y editar la ficha. El precio es el importe de un combo en pesos argentinos. La ficha conserva de uno a cinco SKU en orden de carga. Alta y edición guardan la ficha y sus códigos en una sola transacción. Las fotos, la publicación, la pausa, la eliminación y los endpoints públicos corresponden a tandas posteriores.

## Diferencias respecto del plan

Se implementaron las cuatro operaciones y el inventario de producción acordado. Las decisiones confirmadas antes de escribir código fueron ordenar la página administrativa por ID descendente y distinguir los acentos en la clave de los SKU. Se aplicó `strip()` y luego `toLowerCase(Locale.ROOT)` al comparar. La clave normalizada tiene hasta 320 caracteres para soportar expansiones Unicode al pasar a minúsculas. El valor ingresado conserva el límite de 160. Se ajustó una prueba existente de métricas que asumía que V16 era la última migración.

## Registro técnico de cambios

Las rutas Java de esta sección parten de `Backend/spring-starter/src/main/java/com/ashenox/starter`.

| Tipo de cambio | Archivo y símbolos | Responsabilidad y dependencias directas |
| --- | --- | --- |
| Agregado | `catalog/combo/controller/ComboController.java` · `create`, `list`, `get`, `update` | Expone `POST` y `GET` en `/api/catalog/combos`, y `GET` y `PUT` en `/api/catalog/combos/{id}`. Valida el cuerpo, aplica autorización de método y delega en `ComboService`. |
| Agregados | `catalog/combo/dto/ComboWriteRequest.java`, `ComboResponse.java`, `ComboPageResponse.java` | Comparten el esquema de alta y edición, representan una ficha y envuelven el detalle de cada fila con los metadatos de página. `ComboResponse.from` convierte la colección ordenada en una lista de códigos de exhibición. |
| Agregado | `catalog/combo/service/ComboService.java` · `create`, `update`, `normalizeSkus`, `get`, `list` | Usa `ComboRepository` y valida las entradas en el límite del servicio. Normaliza los SKU, rechaza duplicados, controla las transacciones y arma las respuestas. En edición bloquea la ficha y vacía y vuelve a llenar la colección si cambia la secuencia. El `flush` intermedio permite intercambiar posiciones sin colisiones de unicidad. |
| Agregado | `catalog/combo/repository/ComboRepository.java` · `lockById` y operaciones JPA heredadas | Persiste y consulta el agregado `Combo`. El bloqueo pesimista serializa ediciones de una misma ficha. El listado pagina por ID y el mapeo agrupa la carga de SKU para evitar una lectura por ficha. |
| Agregados | `catalog/combo/model/Combo.java`, `ComboSku.java`, `ComboStatus.java` | La ficha hereda auditoría de `EntidadAuditable`, nace en `DRAFT` y posee la colección ordenada de valores `ComboSku`. `ComboStatus` representa los tres estados previstos. |
| Modificado | `security/config/SecurityConfig.java` · `filterChain` | Agrega `/api/catalog/combos` y `/api/catalog/combos/**` a las rutas de `SUPER_ADMIN`, `ADMIN` y `USER`. La regla se evalúa antes de `anyRequest().authenticated()`. La cadena conserva el orden de filtros y los mecanismos JWT y CSRF vigentes. `ComboHttpTest` ejercita permisos, anonimato y CSRF. |
| Agregado | `Backend/spring-starter/src/main/resources/db/migration/V17__create_combos.sql` | Crea `combos` y `combo_skus` con precio positivo, estados permitidos, índice de publicación, clave foránea y unicidad por ficha. La posición forma parte de la clave primaria y acepta valores de 0 a 4. |

**Inventario.** Nueve tipos de producción nuevos, incluidos tres DTO, un servicio, un controlador, un repositorio y tres tipos de modelo. Dos clases de prueba nuevas y una existente ajustada. Se reutilizaron cuatro tipos de aplicación sin cambios. `EntidadAuditable` aporta marcas de tiempo. `BusinessException`, `ResourceNotFoundException` y `GlobalExceptionHandler` conservan el contrato de errores `400` y `404`. Se modificó una clase de producción existente, `SecurityConfig`.

**Diseño.** Responsabilidad única en la separación entre HTTP y transacciones. `ComboController.update` delega en `ComboService.update`, que coordina el bloqueo y persiste la secuencia. Inversión de dependencias en el acceso a datos. El servicio usa la interfaz `ComboRepository` y Spring Data aporta la implementación. El mapeo de colección de valores mantiene la ficha y sus códigos dentro del mismo agregado.

## Volumen del cambio

Diff respecto al árbol limpio inicial en `d83c310`, incluidos los archivos nuevos. Se excluyen este informe y la actualización de «Resultado de ejecución» del plan.

| Grupo | Agregadas | Eliminadas |
| --- | ---: | ---: |
| Aplicación, incluida seguridad | 299 | 0 |
| Pruebas | 399 | 1 |
| Migración Flyway | 25 | 0 |
| Documentación fuera del resultado | 0 | 0 |
| **Total** | **723** | **1** |

## Tests ejecutados

Se usaron Java 21.0.7, el perfil de prueba y bases locales descartables. Las corridas con MySQL usaron Testcontainers con MySQL 8.4 y Docker 29.3.1. Surefire recibió Byte Buddy como `-javaagent` mediante `-DargLine`.

| Grupo | Ejecución y resultado |
| --- | --- |
| Regresión del backend | `mvnw.cmd test` ejecutó 735 casos. Pasaron 732, fallaron tres aserciones y hubo cero errores y cero omisiones. Las tres clases afectadas pasaron en la reejecución dirigida. |
| Integración HTTP y seguridad | `ComboHttpTest` pasó 6 casos con H2. Cubrió los cuatro endpoints con cada rol habilitado, rechazo del anónimo y de un rol ajeno, CSRF, validación, orden y paginación. |
| Persistencia y concurrencia | `ComboPersistenceMySqlTest` pasó 4 casos con MySQL 8.4. Aplicó V17 y verificó el índice, las restricciones, la independencia de los SKU, el rollback después del `flush` y la espera de una edición mientras otra retenía el bloqueo. |
| Migración con datos existentes | `MetricsMigrationMySqlTest` pasó 1 caso con MySQL 8.4. Aplicó V16 y V17 por separado sobre una base con datos de prueba y verificó que se conservaran los datos y el índice de métricas. |
| Empaquetado | `mvnw.cmd -DskipTests package` terminó con `BUILD SUCCESS`. El JAR contiene los nueve tipos de Combos y `V17__create_combos.sql`. |

El comando dirigido `mvnw.cmd "-Dtest=ComboHttpTest,ComboPersistenceMySqlTest,MetricsMigrationMySqlTest" test` terminó con 11 casos exitosos, cero fallos, cero errores y cero omisiones.

### Tests exitosos

- HTTP devolvió las fichas persistidas con el precio y los SKU en orden. Aceptó uno y cinco SKU, distinguió acentos y rechazó cero, seis, duplicados por mayúsculas o espacios, campos inválidos y precios fuera de rango. La edición rechazada conservó la ficha original.
- MySQL guardó el importe exacto y permitió intercambiar posiciones y repetir un SKU entre combos y con una variante. La edición revertida recuperó los datos anteriores. Las dos ediciones terminaron con fichas completas y el último commit quedó persistido.
- La corrida de regresión cubrió las suites existentes de catálogo, ofertas, seguridad, autenticación y métricas. La reejecución completó la evidencia de las tres clases ajustadas.

### Tests fallidos

Los fallos de la corrida completa fueron las dos aserciones de Combos y la expectativa sobre la cantidad de migraciones de métricas descritas en INC-COMBO-03 a INC-COMBO-05. Los tres casos pasaron al repetirlos. Surefire también forzó el cierre de su JVM al terminar la corrida inicial. Ver INC-COMBO-06.

### Tests faltantes

La corrida completa y la repetición dirigida cubren los escenarios planificados para la tanda. La galería, la publicación y la consulta pública se prueban en sus respectivas tandas.

## Incidentes

### INC-COMBO-01 · Adjunción del agente de pruebas

- **Contexto y comportamiento afectado** · Primera corrida dirigida de `ComboHttpTest` y `ComboPersistenceMySqlTest` en Windows.

- **Esperado** · Que Surefire ejecute los casos y genere los informes.
- **Obtenido** · H2 aplicó V17 y arrancó Spring. La JVM se detuvo durante la adjunción dinámica que inició Mockito. Se interrumpió el intento antes de obtener resultados.
- **Clasificación y causa** · Entorno. El volcado de Surefire registra acceso denegado a la tubería `javatool` al enviar el resultado de la carga del agente.
- **Resolución** · Reiniciar la suite con Byte Buddy como `-javaagent` en `argLine`.
- **Código productivo, tests, configuración y migraciones modificados** · Sin cambios por el incidente.
- **Resultado posterior** · PASS. La ejecución con el agente cargado al inicio produjo los informes y la reejecución dirigida pasó.
- **Riesgo o aprendizaje** · En este entorno, cargar el agente al inicio permite evitar la dependencia de la adjunción dinámica.

### INC-COMBO-02 · Acceso al motor Docker

- **Contexto y comportamiento afectado** · Comprobación de la infraestructura para `ComboPersistenceMySqlTest` y la regresión MySQL.
- **Esperado** · Que el cliente consulte el motor y que Testcontainers pueda iniciar MySQL 8.4.
- **Obtenido** · El acceso a la tubería de Docker Desktop se denegó en la sesión restringida.
- **Clasificación y causa** · Entorno. Restricción de acceso a la tubería.
- **Resolución** · La consulta autorizada respondió con Docker 29.3.1. Se inició la suite con el mismo acceso al motor.
- **Código productivo, tests, configuración y migraciones modificados** · Sin cambios por el incidente.
- **Resultado posterior** · PASS. La regresión y la reejecución dirigida usaron MySQL real sin omisiones.
- **Riesgo o aprendizaje** · Revisar las omisiones de Surefire cuando Testcontainers carece de acceso al motor.

### INC-COMBO-03 · Expectativa de paginación malformada

- **Contexto y comportamiento afectado** · `ComboHttpTest.reportsMissingIdsAndInvalidPagination` con `page=invalida`.
- **Esperado en el primer test** · HTTP `400` con `VALIDATION_ERROR`.
- **Obtenido** · HTTP `400` con `MALFORMED_REQUEST`.
- **Clasificación y causa** · Defecto del test. Spring MVC rechaza el texto al convertirlo a `int` y `GlobalExceptionHandler.handleMalformedRequest` aplica el código vigente. Los enteros fuera de rango alcanzan el servicio.
- **Resolución** · Verificar ambas respuestas con sus códigos específicos.
- **Código productivo, configuración y migraciones modificados** · Sin cambios por el incidente.
- **Tests modificados** · Sí.
- **Resultado posterior** · PASS en la reejecución dirigida.
- **Riesgo o aprendizaje** · El cliente recibe `400` en ambos casos. El código distingue errores de formato y de validación.

### INC-COMBO-04 · Clasificación JDBC de restricciones MySQL

- **Contexto y comportamiento afectado** · `ComboPersistenceMySqlTest.flywayEnforcesPriceStateSkuPositionAndOwnershipAndAddsPublicationIndex`, al intentar persistir un precio igual a cero vía SQL.
- **Esperado en el primer test** · Rechazo de la escritura encapsulado como `DataIntegrityViolationException`.
- **Obtenido** · MySQL rechazó la escritura con el código `3819` y la restricción `ck_combos_precio_positive`. `JdbcTemplate` devolvió `UncategorizedSQLException`.
- **Clasificación y causa** · Defecto del test. La comprobación dependía de una traducción de Spring JDBC que el código de error y el SQLState del servidor no producen en esa operación.
- **Resolución** · Verificar los códigos SQL de restricciones `CHECK`, unicidad y clave foránea.
- **Código productivo, configuración y migraciones modificados** · Sin cambios por el incidente.
- **Tests modificados** · Sí.
- **Resultado posterior** · PASS en la reejecución dirigida.
- **Riesgo o aprendizaje** · El código de la base permite comprobar que cada caso falla por la restricción prevista.

### INC-COMBO-05 · La regresión de métricas asumía que V16 era la última migración

- **Contexto y comportamiento afectado** · `MetricsMigrationMySqlTest.upgradesV14WithoutEnablingCaptureOrChangingCatalog`, que migra una base con datos de métricas desde V15.
- **Esperado en el primer test** · Una migración ejecutada al avanzar a la última versión.
- **Obtenido** · Flyway aplicó V16 y V17. El test se detuvo al comparar dos migraciones con la expectativa de una.
- **Clasificación y causa** · Defecto del test de regresión. La comprobación del salto a V16 usaba un destino que cambia cuando se incorpora una versión.
- **Resolución** · Fijar el paso V15 a V16 de forma explícita. Luego migrar a la versión vigente y conservar las aserciones sobre los datos y el índice de métricas.
- **Código productivo, configuración y migraciones modificados** · Sin cambios por el incidente.
- **Tests modificados** · Sí, en la clase de regresión existente.
- **Resultado posterior** · PASS. Flyway aplicó V16 y V17 y el test verificó los datos de métricas después de ambas.
- **Riesgo o aprendizaje** · Los saltos de versión específicos necesitan un destino fijo. La comprobación posterior con la versión vigente detecta efectos sobre los datos de prueba al agregar migraciones.

### INC-COMBO-06 · Cierre forzado de la JVM de Surefire

- **Contexto y comportamiento afectado** · Cierre de `mvnw.cmd test` después de generar los resultados de 735 pruebas.
- **Esperado** · Cierre normal de la JVM dentro de los 30 segundos después de `System.exit(0)`.
- **Obtenido** · Surefire forzó el cierre. La compilación quedó fallida por las tres aserciones de los incidentes 03 a 05.
- **Clasificación y causa** · Infraestructura de pruebas. El volcado muestra el hilo de cierre de Spring esperando en `HikariPool.shutdown`. La causa raíz de la demora sigue abierta. El mismo síntoma está registrado en el cierre de la tanda 5 de métricas.
- **Resolución** · Registrar el cierre por separado del resultado de las aserciones y repetir las tres clases afectadas.
- **Código productivo, tests, configuración y migraciones modificados** · Sin cambios por el incidente.
- **Resultado posterior** · PENDIENTE para el cierre normal de la suite completa.
- **Riesgo o aprendizaje** · Una corrida completa puede agotar el tiempo de cierre aun cuando Surefire ya haya escrito los resultados.

## Riesgos residuales

- La validación de V17 y los permisos corresponde a bases y sesiones locales descartables. La ejecución contra la base y configuración del entorno de destino queda para su despliegue.
- Sigue abierta la demora de cierre de Surefire en la suite completa. La reejecución dirigida terminó normalmente.

## Decisiones pendientes descubiertas

Ninguna para la tanda 1.

## Archivos de cierre

- [Plan vivo de Combos](plan-implementacion-combos.md)
- Clases de producción y seguridad inventariadas arriba.
- `Backend/spring-starter/src/test/java/com/ashenox/starter/catalog/combo/ComboHttpTest.java`.
- `Backend/spring-starter/src/test/java/com/ashenox/starter/catalog/combo/ComboPersistenceMySqlTest.java`.
- `Backend/spring-starter/src/test/java/com/ashenox/starter/metrics/MetricsMigrationMySqlTest.java`.

## Checklist de cierre

- [x] El alta devuelve el borrador persistido. El detalle y el listado recuperan los datos y el orden de SKU.
- [x] La edición es atómica. El rollback y las ediciones concurrentes quedaron verificados en MySQL 8.4.
- [x] Los tres roles y los rechazos de acceso quedaron verificados.
- [x] V17 verificada en MySQL desde cero y sobre una base con datos. JAR construido e inspeccionado.
- [x] Volumen e inventario cotejados con el diff de la tanda. Incidentes y alcance de la evidencia registrados.

Para la revisión, priorizar las restricciones de V17, el bloqueo y los dos `flush` de la edición, y la regla de roles de las rutas de Combos.
