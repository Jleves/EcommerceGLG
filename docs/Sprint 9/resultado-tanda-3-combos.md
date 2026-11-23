# Sprint 9 · Resultado de la tanda 3 de Combos

**Estado** · COMPLETA para el criterio de la tanda. Verificada localmente el 23 de noviembre de 2026. La regresión completa conserva un fallo de métricas reproducido en el commit base y un incidente de cierre de Surefire.

## Cambios realizados

- El personal puede publicar, reactivar, pausar y eliminar combos. Publicar exige una portada disponible. Pausar un borrador devuelve `409 RESOURCE_CONFLICT`. El `PUT` devuelve la ficha administrativa y el `DELETE` devuelve `204` después de confirmar el retiro en la base.
- El visitante puede listar y abrir combos publicados. El listado pagina por fecha de publicación e ID y resuelve las portadas en bloque. La ficha devuelve los SKU y las fotos disponibles en su orden. Pausar o eliminar retira el combo del listado y hace que la ficha responda `404`.
- El borrado retira la ficha, los SKU y la galería en una transacción que también deja ambas claves de cada foto listas para que las procese la tarea existente. Las reservas pendientes o en escritura quedan recuperables.

## Diferencias respecto del plan

La implementación sigue el alcance aprobado. Respecto del mapa original, se incorporaron `ComboPublicationRequest` para validar estrictamente el booleano `publicado` y `ComboPublicationConflictException` para representar los dos conflictos acordados. También se amplió `PublicAnonymousRoutes` para que un visitante con una sesión vencida pueda acceder a los dos GET con el mismo criterio que en productos. En la regresión se identificó una aserción de la tanda 1 cuya expectativa cambia con el contrato público acordado.

## Registro técnico de cambios

Las rutas Java de producción parten de `Backend/spring-starter/src/main/java/com/ashenox/starter`.

| Cambio | Ruta y símbolos | Responsabilidad y dependencias directas |
| --- | --- | --- |
| Agregado | `catalog/combo/dto/ComboPublicationRequest.java` · `fromJson` | Valida con Jackson y Jakarta Validation que `publicado` sea un booleano JSON. Lo recibe `ComboController`. |
| Modificado | `catalog/combo/controller/ComboController.java` · `setPublication`, `delete` | Expone `PUT /{id}/publication` y `DELETE /{id}` bajo `/api/catalog/combos`. Delega en `ComboService` y devuelve `200` con `ComboResponse` o `204`. |
| Modificados | `catalog/combo/service/ComboService.java` · `setPublication`, `delete`. `catalog/combo/model/Combo.java` · `publish`, `pause` | El servicio bloquea la ficha con `ComboRepository.lockById`, verifica la portada y coordina el retiro con `ComboImageService`. La entidad registra el estado y la fecha de una publicación nueva. El servicio toma la fecha con precisión compatible con `DATETIME(6)`. |
| Modificado | `catalog/combo/repository/ComboRepository.java` · `findByEstado`, `findByIdAndEstado` | Filtra por estado en la base. `PublicComboService` usa las consultas con el orden y paginado acordados. |
| Modificados | `catalog/combo/image/service/ComboImageService.java` · `hasPublishedPrimary`, `listPublished`, `primaryThumbnailUrls`, `removeForDeletion`, `requireCleanup`. `catalog/combo/image/repository/ComboImageRepository.java` · consultas de existencia de portada, portadas por página y galería completa | El servicio consulta la galería y genera URLs con `ProductImageUrlService`. Para el borrado exige la transacción del llamador, bloquea cada operación mediante `ComboImageStorageOperationRepository.findByComboIdAndImageId` y vacía las fotos antes de retirar la ficha por la FK de V18. Comparte el registro de limpieza con el borrado de una foto. |
| Agregados | `catalog/combo/controller/PublicComboController.java` y `catalog/combo/service/PublicComboService.java` · `list`, `get` | El controlador expone los dos GET. El servicio usa `ComboRepository` y `ComboImageService` dentro de una transacción de lectura repetible para obtener una vista consistente de ficha, SKU y fotos o de página y portadas. |
| Agregados | `catalog/combo/dto/PublicComboSummaryResponse.java`, `PublicComboPageResponse.java`, `PublicComboDetailResponse.java` | Definen el contrato de tarjeta, página y ficha. La ficha reutiliza `ComboImageResponse` para posición, portada y URLs de cada foto. |
| Agregado y modificado | `catalog/combo/service/ComboPublicationConflictException.java` y `shared/error/GlobalExceptionHandler.java` · `handleComboConflict` | Devuelven `409 RESOURCE_CONFLICT` en los dos conflictos de publicación y conservan el mapeo de los conflictos de galería. Los errores `400` y `404` usan los mapeos existentes. |
| Modificados | `security/config/SecurityConfig.java` · cadena de seguridad. `security/jwt/PublicAnonymousRoutes.java` · `matches` | La cadena habilita solo los GET de listado y detalle de combos. El filtro JWT usa el segundo archivo para continuar como anónimo ante una sesión vencida o una credencial rechazada según su política existente. La autorización administrativa, CSRF y el orden de filtros se conservan. `ComboPublicationHttpTest` verifica acceso anónimo, sesión vencida, los tres roles, un rol ajeno y protección de mutaciones. |

**Inventario** · 7 tipos Java nuevos de producción. Un controlador, un servicio, cuatro DTO y una excepción. Se reutilizaron 21 tipos de aplicación del inventario aprobado. Los 9 tipos modificados figuran en la tabla. Los 12 usados sin cambios fueron `ComboStatus`, `ComboSku`, `ComboResponse`, `ComboImage`, `ComboImageResponse`, `ComboImageStorageOperation`, `ComboImageStorageOperationRepository`, `ComboImageCleanupJob`, `ProductImageUrlService`, `BusinessException`, `ResourceNotFoundException` y `ApiErrorCode`. Se agregaron 2 clases de prueba y se actualizó una existente.

**Diseño** · Responsabilidad única en el flujo público. `PublicComboController.list` recibe los parámetros HTTP y `PublicComboService.list` selecciona los publicados, pide las portadas en un lote y construye la página. En el flujo de borrado, `ComboService.delete` controla la transacción de la ficha, `ComboImageService.removeForDeletion` conserva las operaciones de la galería y `ComboImageCleanupJob` procesa S3. La inversión de dependencias se aplica con las interfaces Spring Data que encapsulan las consultas y el bloqueo.

## Volumen del cambio

Diff de la tanda desde el árbol de trabajo con base en `dcce3e2`. Incluye los archivos nuevos. Excluye los cambios previos de las tandas 1 y 2 y el propio resultado, incluido su enlace en el plan vivo.

| Grupo | Archivos | Agregadas | Eliminadas |
| --- | ---: | ---: | ---: |
| Aplicación | 16 | 235 | 8 |
| Pruebas | 3 | 571 | 1 |
| Documentación fuera del resultado | 0 | 0 | 0 |
| Configuración y migraciones | 0 | 0 | 0 |
| **Total** | **19** | **806** | **9** |

## Tests ejecutados

Se usaron Java 21.0.7 y Byte Buddy 1.18.10 como agente de Surefire. La corrida dirigida ejecutó 20 casos con cero fallos, errores u omisiones. Usó H2 para HTTP, y MySQL 8.4 sobre Docker 29.3.1 para persistencia y concurrencia. S3 se simuló para observar las claves y controlar la escritura concurrente.

| Grupo | Comando o clase | Qué demostró | Resultado |
| --- | --- | --- | --- |
| Integración HTTP y seguridad | `ComboPublicationHttpTest` | Contrato de publicación, visibilidad, paginación, un solo lote de portadas, códigos y galería ordenados, sesión vencida, roles, CSRF y retiro de las rutas públicas | PASS · 16 casos |
| Integración MySQL y concurrencia | `ComboPublicationMySqlTest` | Rollback de ficha, SKU, foto y operación, recuperación tras interrupción y escritura tardía, borrado concurrente y aislamiento del producto con igual ID y SKU | PASS · 4 casos |
| Regresión completa del backend | `mvnw.cmd test` | Ejecutó catálogo, galería, autenticación, seguridad y métricas. Los 20 casos nuevos pasaron también en esta corrida. | FAIL · 769 casos, 766 exitosos, 3 fallos, 0 errores y 0 omisiones |
| Repetición dirigida HTTP y galería | `ComboHttpTest`, `ComboPublicationHttpTest`, `ComboImageHttpTest`, `PublicProductHttpTest`, `ProductImageFlowTest` | Comprobó el contrato actualizado del borrador y repitió las regresiones de imágenes y lectura pública. | PASS · 45 casos, 0 fallos, errores u omisiones |
| Regresión MySQL de imágenes de productos | `mvnw.cmd -Dtest=ProductImageMySqlIT test` | Concurrencia por el último cupo, portada y borrado de productos | PASS · 2 casos |
| Empaquetado | `mvnw.cmd -DskipTests package` | El JAR contiene los siete tipos de producción nuevos y las migraciones V17 y V18. | PASS |

### Tests exitosos

- Una publicación repetida conservó la fecha. Editar precio, descripción, SKU y portada conservó el orden. Pausar ocultó el combo y reactivarlo lo llevó al principio con su identidad, SKU y fotos.
- Al revertir la transacción de eliminación, la ficha y sus datos volvieron a estar disponibles junto con la operación de la foto en estado publicado.
- Durante una escritura activa, la ficha seguía visible con su galería confirmada hasta el commit. El borrado esperó la escritura, evitó que la carga se publicara y dejó sus claves listas para la tarea. Una reserva interrumpida también conservó su revisión para limpiar un objeto que llegó tarde.
- El producto con el mismo ID, su variante con el mismo SKU, su precio y los dos objetos de su foto quedaron disponibles después de limpiar el combo.

### Tests fallidos

La primera corrida HTTP se detuvo durante el arranque del contexto. La corrida dirigida posterior ejecutó todos sus casos. La suite completa registró tres aserciones fallidas y un cierre forzado de Surefire. Los casos de Combos e imágenes de productos pasaron en la repetición dirigida. La falla de métricas se reprodujo en el commit base. Los incidentes INC-COMBO-09 e INC-COMBO-11 a INC-COMBO-14 documentan cada caso.

### Tests faltantes

Se ejecutaron todos los escenarios de prueba definidos para la tanda 3. La verificación de entrega y borrado en AWS de destino queda para la tanda 7. En la tanda 3, el almacenamiento simulado permitió verificar la recuperación de cargas y el aislamiento de claves. Los permisos efectivos del bucket y la latencia de CloudFront pueden afectar cuándo dejan de estar disponibles las URLs cacheadas. Verificar esos puntos con los objetos de prueba previstos en staging.

## Incidentes

### INC-COMBO-09 · Configuración de métricas en la prueba HTTP inicial

- **Contexto y comportamiento afectado** · Inicialización de Spring de `ComboPublicationHttpTest`.
- **Esperado** · Que el contexto arranque y se ejecuten las 16 pruebas HTTP.
- **Obtenido** · Los 16 casos quedaron con error de inicialización antes de ejecutar sus aserciones.
- **Clasificación y causa** · Entorno. La captura de métricas estaba habilitada y requería una clave de arranque de 256 bits en Base64 que el proceso de Maven no tenía.
- **Resolución** · Se generó una clave efímera de prueba en `METRICS_BOOTSTRAP_KEY` para el proceso y se repitió la corrida.
- **Código productivo modificado** · no.
- **Tests modificados** · no.
- **Configuración o migraciones modificadas** · no.
- **Resultado posterior** · PASS. Los 16 casos HTTP se ejecutaron.
- **Riesgo o aprendizaje** · El arranque del perfil de pruebas con captura activa requiere la variable de entorno correspondiente.

### INC-COMBO-10 · Acceso restringido a Docker Desktop

- **Contexto y comportamiento afectado** · Comprobación del motor para iniciar MySQL 8.4 con Testcontainers.
- **Esperado** · Que Docker informe su versión y permita iniciar los contenedores de prueba.
- **Obtenido** · Acceso denegado a la tubería del motor en la sesión restringida.
- **Clasificación y causa** · Entorno. Restricción de acceso a la tubería de Docker Desktop.
- **Resolución** · Se consultó Docker y se ejecutaron las pruebas con acceso autorizado al motor.
- **Código productivo modificado** · no.
- **Tests modificados** · no.
- **Configuración o migraciones modificadas** · no.
- **Resultado posterior** · PASS. Los cuatro casos dirigidos de MySQL se ejecutaron sin omisiones.
- **Riesgo o aprendizaje** · La ejecución local de las pruebas MySQL depende del acceso al motor.

### INC-COMBO-11 · Expectativa anterior al habilitar el detalle público

- **Contexto y comportamiento afectado** · `ComboHttpTest.rejectsAnonymousRequestsUnauthorizedRolesAndMissingCsrf` consulta en forma anónima el detalle de un borrador.
- **Esperado por el test inicial** · `401`, correspondiente a la regla anterior que denegaba la ruta pública.
- **Obtenido** · `404`, que cumple el contrato de la tanda 3 para un borrador.
- **Clasificación y causa** · Cambio deliberado de contrato. La ruta ahora admite visitas anónimas y el estado del combo decide si existe una ficha pública.
- **Resolución** · Actualizar solo la aserción pública a `404 RESOURCE_NOT_FOUND` y conservar las comprobaciones de los permisos administrativos y CSRF.
- **Código productivo modificado para resolver el incidente** · no.
- **Tests modificados** · sí, una aserción HTTP de la tanda 1.
- **Configuración o migraciones modificadas** · no.
- **Resultado posterior** · PASS. Los seis casos de `ComboHttpTest` pasaron en la repetición dirigida.
- **Riesgo o aprendizaje** · Los tests de etapas anteriores pueden fijar restricciones temporales de rutas que se habilitan en una tanda posterior.

### INC-COMBO-12 · Reintento de limpieza de imágenes de productos

- **Contexto y comportamiento afectado** · `ProductImageFlowTest.failedDeleteCleanupRetriesWithoutRestoringPhoto` fuerza un fallo de borrado y llama a la tarea de limpieza.
- **Esperado** · Que la tarea procese la operación, registre un intento y conserve la foto fuera de la galería.
- **Obtenido** · El contador fue cero. El informe individual muestra que la tarea procesó otra operación y dejó una pendiente.
- **Clasificación y causa** · Causa todavía no determinada. La operación quedó pendiente en la primera selección de la tarea. El código de imágenes de productos y la prueba no se modificaron en esta tanda.
- **Resolución** · En una copia aislada de `dcce3e2` pasaron los nueve casos de `ProductImageFlowTest`. Los nueve casos pasaron también al repetir la clase con la tanda aplicada, conservando sus expectativas.
- **Código productivo modificado para resolver el incidente** · no.
- **Tests modificados para resolver el incidente** · no.
- **Configuración o migraciones modificadas** · no.
- **Resultado posterior** · PASS en la repetición dirigida. La causa del fallo inicial sigue abierta.
- **Riesgo o aprendizaje** · La prueba ejecuta la tarea inmediatamente después de registrar una fecha de limpieza.

### INC-COMBO-13 · Configuración por defecto de métricas

- **Contexto y comportamiento afectado** · `MetricsConfigurationTest.productionDefaultsLeaveCaptureOffWithoutAKey` carga la configuración de producción sin variables de entorno.
- **Esperado** · Que el contexto inicie con la captura de métricas deshabilitada.
- **Obtenido** · La inicialización falla porque la configuración activa la captura por defecto y la validación exige una clave.
- **Clasificación y causa** · Contradicción preexistente entre la configuración y la prueba. `application.properties` usa `METRICS_ENABLED:true` como valor por defecto. La prueba reemplaza las propiedades de entorno y de sistema.
- **Resolución** · Se reprodujo el mismo fallo en una copia aislada de `dcce3e2`. Se preservaron la configuración de métricas y sus pruebas.
- **Código productivo modificado para resolver el incidente** · no.
- **Tests modificados para resolver el incidente** · no.
- **Configuración o migraciones modificadas** · no.
- **Resultado posterior** · FAIL reproducido en la base. Los otros dos casos de la clase pasaron.
- **Riesgo o aprendizaje** · El resultado de la regresión completa conserva este fallo de base. Un entorno de producción sin configuración explícita de métricas puede detenerse en el arranque.

### INC-COMBO-14 · Cierre forzado de la JVM de Surefire

- **Contexto y comportamiento afectado** · Cierre de la JVM al terminar la suite completa.
- **Esperado** · Que la JVM se detenga una vez informados los resultados.
- **Obtenido** · Surefire forzó el cierre al superar los 30 segundos. Se informaron los 769 resultados. El comando falló por las tres aserciones registradas.
- **Clasificación y causa** · Entorno de pruebas. El volcado muestra a `SpringApplicationShutdownHook` esperando en `HikariPool.shutdown`. El mismo síntoma está registrado en las tandas 1 y 2.
- **Resolución** · Se contrastó el resumen de Surefire con el volcado y se conservó el resultado individual de cada grupo.
- **Código productivo modificado para resolver el incidente** · no.
- **Tests modificados para resolver el incidente** · no.
- **Configuración o migraciones modificadas** · no.
- **Resultado posterior** · PENDIENTE para el cierre limpio de la regresión completa.
- **Riesgo o aprendizaje** · La JVM puede seguir esperando el cierre de los pools MySQL después de informar los resultados.

## Riesgos residuales

- El borrado puede esperar si una escritura de S3 conserva el bloqueo de su operación. Un fallo de almacenamiento puede postergar la eliminación física de los objetos hasta los reintentos de la tarea. Una vez confirmado el borrado en MySQL, las solicitudes públicas posteriores dejan de obtener la ficha.
- Una URL de imagen previamente cacheada puede seguir disponible temporalmente en CloudFront. Las pruebas locales verificaron la API y la limpieza con almacenamiento simulado. Los permisos y la entrega efectiva en AWS corresponden a la verificación de staging de la tanda 7.
- La prueba H2 de reintento de productos puede volver a fallar en la corrida completa. La repetición dirigida y la prueba MySQL de imágenes de productos pasaron. El cierre de Hikari durante la suite completa sigue siendo un incidente de entorno.

## Decisiones pendientes descubiertas

Ninguna. Se confirmaron antes de implementar el cuerpo booleano de publicación y el `409` al intentar pausar un borrador.

## Archivos modificados

- Aplicación. Los 16 archivos del registro técnico.
- Pruebas. Nuevos `ComboPublicationHttpTest.java` y `ComboPublicationMySqlTest.java`, y actualizado `ComboHttpTest.java`, en `Backend/spring-starter/src/test/java/com/ashenox/starter/catalog/combo`.
- Documentación. Este informe y el resultado de la tanda 3 en el plan vivo.

## Cierre

- [x] Listado y ficha públicos muestran exclusivamente combos publicados.
- [x] Pausa, reactivación, orden, permisos y CSRF verificados.
- [x] Eliminación atómica y limpieza recuperable bajo fallo y concurrencia verificadas en MySQL.
- [x] Aislamiento de precio, SKU y fotos de productos verificado en MySQL.
- [x] Regresión completa ejecutada, con los incidentes documentados y los casos de Combos e imágenes de productos repetidos.
- [x] Regresión MySQL de productos ejecutada y JAR generado e inspeccionado.

Para revisar la tanda, priorizar la transacción entre `ComboService.delete` y `ComboImageService.removeForDeletion`, y la prueba concurrente que observa el retiro después del commit. Es el límite que permite ocultar la ficha y conservar las dos claves de cada imagen.
