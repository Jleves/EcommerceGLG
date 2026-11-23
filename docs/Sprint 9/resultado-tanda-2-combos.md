# Sprint 9 · Resultado de la tanda 2 de Combos

**Estado** · COMPLETA. Verificada localmente el 23 de noviembre de 2026.

## Cambios realizados

La API administrativa permite listar, subir, reordenar y borrar fotos de un combo, y elegir su portada. La galería admite hasta cinco fotos contando las cargas pendientes. La primera foto disponible queda como portada. Al quitar la portada, se promueve la primera restante y se compactan las posiciones. Un combo publicado debe conservar al menos una foto disponible.

Cada carga reserva su cupo y guarda ambas claves antes de contactar S3. Al completar las dos escrituras, la API devuelve las URLs de CloudFront. El borrado de una foto la retira de la respuesta en la misma transacción que agenda la limpieza. El proceso programado reintenta los borrados fallidos y conserva las claves de las escrituras inciertas para volver a borrarlas cada 24 horas después de cada éxito.

## Diferencias respecto del plan

- Se aplicaron las decisiones confirmadas sobre la portada y las revisiones sin vencimiento. Una escritura se considera incierta si quedó interrumpida, si el SDK reportó reintentos o si no se recibió el recuento de reintentos. Conservar las claves en esos casos permite recuperar un objeto que aparezca después del primer borrado.
- El mapa de la tanda describía la reutilización de almacenamiento. Se amplió `S3ImageStorage` con una operación que informa la incertidumbre y se agregó `ComboImageConflictException` para aplicar el contrato de errores de la galería. Las llamadas de productos conservan el método original.
- El vencimiento de la reserva y la reprogramación se guardan en MySQL. Las revisiones periódicas y las limpiezas nuevas tienen lotes separados. La eliminación de la ficha, la publicación y la lectura pública corresponden a la tanda 3.

## Registro técnico de cambios

Las rutas Java de esta tabla parten de `Backend/spring-starter/src/main/java/com/ashenox/starter`.

| Tipo de cambio | Archivo y símbolos | Responsabilidad y dependencias directas |
| --- | --- | --- |
| Agregado | `catalog/combo/image/controller/ComboImageController.java` · `list`, `upload`, `setPrimary`, `reorder`, `delete` | Expone las cinco operaciones en `/api/catalog/combos/{comboId}/images`. Valida `imageIds`, recibe la parte multipart `file` y delega en `ComboImageService`. Usa `@PreAuthorize` para los tres roles habilitados. |
| Agregados | `catalog/combo/image/dto/ComboImageResponse.java`, `ComboImageOrderRequest.java` | Definen el contrato HTTP. La respuesta devuelve ID, posición, portada y URLs. La solicitud recibe la lista completa de IDs de la galería. |
| Agregado | `catalog/combo/image/service/ComboImageService.java` · `reserve`, `writeObjects`, `publish`, `abandon`, `setPrimary`, `reorder`, `delete` | Usa el bloqueo de `ComboRepository` para las mutaciones. Separa las transacciones de reserva, escritura y publicación de la foto. Genera ambas versiones mediante `ImageProcessor`, comprueba la reserva bajo bloqueo, produce las URLs con `ProductImageUrlService` y deja la limpieza registrada antes de retirar la foto. |
| Agregados | `catalog/combo/image/model/ComboImage.java`, `ComboImageStorageOperation.java` | Guardan el estado de la foto y el de su operación. `thumbnailKey` y `detailKey` construyen claves con IDs y revisión propios. `writesCompleted`, `requireCleanup`, `cleanupSucceeded` y `retryAt` reflejan las transiciones persistentes. Los modelos reutilizan `EntidadAuditable`. |
| Agregados | `catalog/combo/image/repository/ComboImageRepository.java`, `ComboImageStorageOperationRepository.java` | Consultan por combo, cuentan reservas, seleccionan lotes vencidos por estado y bloquean operaciones antes de cambiar su estado o contactar a S3. Son dependencias del servicio y de la tarea programada. |
| Agregado | `catalog/combo/image/storage/ComboImageCleanupJob.java` · `run`, `prepare`, `removeObjects`, `recordFailure` | Usa los repositorios y `S3ImageStorage`. Comprueba claves y estado, libera la reserva vencida, borra las dos variantes bajo el bloqueo de la operación y usa la política de reintentos de `AppProperties`. |
| Agregado y modificado | `catalog/combo/image/service/ComboImageConflictException.java` y `shared/error/GlobalExceptionHandler.java` · `handleComboImageConflict` | Devuelven `409 RESOURCE_CONFLICT` para cupo completo, reserva vencida o retiro de la única foto de un combo publicado. Los errores de validación, recursos ausentes y fallos de imágenes reutilizan los mapeos existentes. |
| Modificado | `catalog/product/image/storage/S3ImageStorage.java` · `putAndReportUncertainty`, `putRequest` | Comparte la construcción de la solicitud WebP y registra la métrica de reintentos únicamente para la variante nueva. Los métodos de escritura y borrado de productos conservan bucket, tipo de contenido y política de caché. |
| Agregado | `Backend/spring-starter/src/main/resources/db/migration/V18__create_combo_images.sql` | Crea `combo_images` y `combo_image_storage_operations`. Añade la restricción de portada única y los índices de galería y vencimiento. Las operaciones mantienen sus claves después de retirar la foto o la ficha. |

**Inventario.** Se agregaron 10 tipos Java de producción de nivel superior. Un controlador, un servicio, dos DTO, dos entidades con sus enumeraciones internas, dos repositorios, una tarea programada y una excepción. Se reutilizaron 15 tipos existentes de aplicación. Se ampliaron `S3ImageStorage` y `GlobalExceptionHandler`. Se reutilizaron sin edición `Combo`, `ComboStatus`, `ComboRepository`, `ImageProcessor`, `ProductImageUrlService`, `AppProperties`, `EntidadAuditable`, `SecurityConfig`, `BusinessException`, `ResourceNotFoundException`, `InvalidProductImageException`, `ImageProcessingUnavailableException` e `ImageStorageUnavailableException`. Se agregaron dos clases de prueba y se amplió una existente.

**Seguridad.** La regla existente para `/api/catalog/combos/**` cubre los nuevos endpoints y el controlador aplica la misma autorización de método. La cadena y el orden de filtros JWT y CSRF se conservaron. `ComboImageHttpTest` ejercita el acceso con los tres roles, el rechazo del anónimo y de un rol ajeno, y el requisito de CSRF.

**Diseño.** Responsabilidad única en el controlador, que traduce HTTP, el servicio, que coordina la galería, y la tarea, que recupera operaciones. Inversión de dependencias en las consultas y los bloqueos mediante interfaces Spring Data. La persistencia de una operación antes de llamar a S3 permite que una instancia de la tarea retome el trabajo desde MySQL tras una interrupción. La restricción de portada en la base complementa el bloqueo del combo.

## Volumen del cambio

Diff de la tanda respecto al estado inicial de `d3885bc` con el resultado de la tanda 1 ya presente en el árbol de trabajo. Incluye archivos nuevos y excluye el informe y el enlace de resultado del plan.

| Grupo | Archivos | Agregadas | Eliminadas |
| --- | ---: | ---: | ---: |
| Aplicación | 12 | 646 | 3 |
| Pruebas | 3 | 527 | 1 |
| Migración Flyway | 1 | 42 | 0 |
| Documentación fuera del resultado | 0 | 0 | 0 |
| **Total** | **16** | **1.215** | **4** |

## Tests ejecutados

Las corridas se ejecutaron con Java 21.0.7, Byte Buddy 1.18.10 como agente de Surefire, H2 y Testcontainers con MySQL 8.4 sobre Docker 29.3.1. Se simuló S3 para inyectar fallos y controlar la llegada de objetos. La corrida dirigida con `-Dtest=ComboImageHttpTest,ComboImageMySqlTest,S3ImageStorageTest` terminó con 15 casos exitosos y `BUILD SUCCESS`.

| Grupo | Ejecución y resultado |
| --- | --- |
| Integración HTTP y seguridad | `ComboImageHttpTest` pasó 7 casos. Verificó los cinco endpoints, acceso, CSRF, validaciones y códigos HTTP. |
| Integración MySQL y concurrencia | `ComboImageMySqlTest` pasó 6 casos. Verificó V18, el quinto cupo, la portada única, los reintentos y la recuperación. |
| Unitarios de almacenamiento | `S3ImageStorageTest` pasó 2 casos. Verificó el contrato de escritura existente y distinguió entre cero reintentos, reintentos y métrica ausente. |
| Regresión del backend | `mvnw.cmd test` pasó 749 casos, con cero fallos, errores y omisiones. Incluyó las pruebas dirigidas, las de imágenes de productos, migraciones, catálogo, autenticación y permisos. Maven devolvió `BUILD SUCCESS` con un incidente de cierre de JVM. |
| Regresión MySQL de imágenes de productos | `mvnw.cmd -Dtest=ProductImageMySqlIT test` pasó 2 casos. Verificó la concurrencia por el último cupo y el ciclo de portada y borrado de productos con V18 aplicada. |
| Empaquetado | `mvnw.cmd -DskipTests package` terminó con `BUILD SUCCESS`. La inspección del JAR confirmó los diez tipos de producción, sus dos enumeraciones internas y V18. |

### Tests exitosos

- H2 y MySQL aplicaron V18. La prueba de MySQL forzó una segunda portada por SQL y la base la rechazó.
- Dos cambios concurrentes de portada terminaron con una sola portada en MySQL. La quinta carga mantuvo su cupo mientras escribía y se rechazó la sexta. La API dejó la foto pendiente fuera del listado.
- Tras fallar la segunda escritura, el cupo volvió a estar disponible. Ante el fallo de uno de los borrados, la tarea programó y ejecutó otro intento para ambas claves. Las fotos de otro combo y la clave de producto de prueba se conservaron.
- Una instancia nueva de la tarea recuperó una carga interrumpida desde MySQL. El objeto simulado que llegó después del primer borrado se eliminó en la revisión siguiente. Una operación de resultado confirmado cerró su limpieza incluso después de eliminarse la ficha de prueba.

### Tests fallidos

Las tres corridas terminaron con cero fallos, errores y omisiones de casos. La regresión completa requirió un cierre forzado de la JVM de pruebas después de obtener todos los resultados. Ver INC-COMBO-08.

### Tests faltantes

Se ejecutaron todos los casos previstos para el cierre de la tanda 2. La escritura, entrega y limpieza en AWS de destino quedan para la tanda 7. Las pruebas locales ejercitan el cliente compartido y la recuperación ante fallos simulados. Los permisos efectivos, la entrega por CloudFront y la latencia del entorno de destino se comprobarán con la prueba de staging de esa tanda.

## Incidentes

### INC-COMBO-07 · Acceso a Docker Desktop

- **Contexto y comportamiento afectado** · Consulta previa al motor para iniciar MySQL 8.4 con Testcontainers.
- **Esperado** · Que Docker informe la versión del motor.
- **Obtenido** · Acceso denegado a la tubería de Docker Desktop en la sesión restringida.
- **Clasificación y causa** · Entorno. Restricción de acceso a la tubería del motor.
- **Resolución** · La consulta autorizada informó Docker 29.3.1 y la corrida dirigida accedió a MySQL fuera del sandbox.
- **Código productivo modificado** · no.
- **Tests modificados** · no.
- **Configuración o migraciones modificadas** · no.
- **Resultado posterior** · PASS. Los seis casos de MySQL de la tanda se ejecutaron sin omisiones.
- **Riesgo o aprendizaje** · La ejecución local de MySQL depende del acceso al motor.

### INC-COMBO-08 · Cierre forzado de Surefire

- **Contexto y comportamiento afectado** · Cierre de la JVM de pruebas de la regresión completa del backend.
- **Esperado** · Que la JVM de pruebas termine normalmente después de informar los resultados.
- **Obtenido** · Surefire forzó el cierre 30 segundos después de `System.exit(0)`. Los 749 casos quedaron informados con cero fallos, errores y omisiones. Maven devolvió `BUILD SUCCESS`.
- **Clasificación y causa** · Entorno de pruebas. El volcado muestra a `SpringApplicationShutdownHook` esperando el cierre de Hikari. El log registra conexiones a MySQL cerradas o rechazadas en ese tramo. El mismo síntoma figura en la tanda 1.
- **Resolución** · Se contrastaron los informes, el resultado de Maven y el volcado. Las corridas separadas de galería y de imágenes de productos terminaron correctamente.
- **Código productivo modificado** · no.
- **Tests modificados** · no.
- **Configuración o migraciones modificadas** · no.
- **Resultado posterior** · PASS para los casos de regresión. PENDIENTE para el cierre limpio de la JVM en la corrida completa.
- **Riesgo o aprendizaje** · La suite completa puede volver a agotar el tiempo de cierre con los contextos de MySQL. Conviene verificar el resumen de casos junto con el código de salida.

## Riesgos residuales

- Las cargas inciertas acumulan registros y dos solicitudes de borrado por revisión exitosa. El tiempo hasta procesarlas depende del volumen, del tamaño de lote y de la disponibilidad del proceso programado.
- Las operaciones de S3 usan un bloqueo por carga. Una demora en S3 o un reinicio del proceso puede posponer la resolución hasta que se ejecute el trabajo de limpieza.
- La validación real de permisos de almacenamiento y entrega en CloudFront corresponde a la tanda 7.

## Decisiones pendientes descubiertas

Ninguna. Se registraron las decisiones resueltas antes de implementar en «Diferencias respecto del plan».

## Archivos modificados

- Aplicación y migración. Los archivos de las filas del registro técnico.
- Pruebas. Nuevos `catalog/combo/image/ComboImageHttpTest.java` y `catalog/combo/image/ComboImageMySqlTest.java`. Ampliado `catalog/product/image/S3ImageStorageTest.java`. Las rutas de prueba parten de `Backend/spring-starter/src/test/java/com/ashenox/starter`.
- Documentación. Este informe y el resultado de la tanda 2 del plan vivo.

## Cierre

- [x] Galería administrativa con cupo, portada y orden verificados.
- [x] V18 aplicada en MySQL 8.4 y portada única respaldada por la base.
- [x] Fallos de escritura y borrado, reinicio, escritura tardía y aislamiento de claves verificados.
- [x] Regresión completa y regresión MySQL de imágenes de productos ejecutadas. Incidente de cierre documentado.
- [x] JAR generado e inspeccionado con los tipos de la galería y V18.

Para revisar la tanda, priorizar los límites transaccionales entre `ComboImageService` y `ComboImageCleanupJob`, y la persistencia de claves y portada en V18. Son los puntos que determinan si una reserva puede publicar o si una operación debe seguir limpiándose.
