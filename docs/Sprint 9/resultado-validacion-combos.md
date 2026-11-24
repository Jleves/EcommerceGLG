# Sprint 9 · Resultado de validación integral de Combos

**Estado · PARCIAL**

**Inicio de la validación · 23 de noviembre de 2026**

El recorrido local pasó con Edge, React, Spring HTTP y MySQL descartable. Los dos intentos de staging se detuvieron al resolver credenciales AWS, antes de crear los combos de prueba o enviar solicitudes a S3 o CloudFront. La regresión y el empaquetado con pruebas reprodujeron el fallo preexistente de métricas.

## Cambios realizados

Se agregaron dos clases Java de pruebas y un script Playwright. Se actualizaron la guía e2e y el registro de la tanda en el plan. Los ejecutores de Java son optativos y Surefire los selecciona por nombre.

### Diferencias respecto del plan original

El mapa original preveía el script Playwright y este informe. Se agregaron los dos ejecutores Java para iniciar Spring con MySQL descartable, comprobar la persistencia y separar el resultado local del de AWS. Se actualizó la guía e2e para que se puedan repetir ambos recorridos.

### Registro técnico de cambios

| Cambio | Símbolos y propósito | Dependencias directas |
| --- | --- | --- |
| Nuevo [ComboBrowserIT.java](../../Backend/spring-starter/src/test/java/com/ashenox/starter/catalog/combo/ComboBrowserIT.java) | `validatesCampaignFromDraftToCleanup` concilia filas y objetos al concluir el ciclo. `configureStorage` simula el fallo de escritura del detalle después de guardar la miniatura. `seed` prepara un usuario y un producto. `runBrowser` ejecuta y recoge el diagnóstico de Playwright. | Spring Boot, Testcontainers, MySQL, Flyway, `S3ImageStorage` simulado, `ComboImageCleanupJob` y Node. |
| Nuevo [combos-lifecycle.mjs](../../Frontend/react-starter/e2e/combos-lifecycle.mjs) | `run` maneja los contextos de personal y comprador. `createCombo`, `upload`, `publication`, `remove`, `openPublicList` y `verifyQuote` prueban la UI, las respuestas HTTP y el texto de las consultas interceptadas. | Vite, Playwright, navegador y Spring por el proxy local. |
| Nuevo [ComboImageStagingIT.java](../../Backend/spring-starter/src/test/java/com/ashenox/starter/catalog/combo/image/ComboImageStagingIT.java) | `writesServesAndCleansOnlyThisRunsImages` ejecuta la prueba externa. `verifyDelivery` comprueba lectura firmada y WebP. `deleteAndVerify` consulta cada clave retirada después del job. `recoverFixtures` limita la recuperación a las dos fichas creadas por la prueba y sus claves. | MySQL descartable, `ComboService`, `ComboImageService`, `ComboImageCleanupJob`, SDK de AWS y cliente HTTP. |
| Modificada [guía e2e](../../Frontend/react-starter/e2e/README.md) | Documenta los dos comandos, el acceso requerido y la ubicación de la evidencia. | Surefire y Playwright. |
| Modificado [plan de Sprint 9](plan-implementacion-combos.md#tanda-7--validación-integral) | Actualiza el estado de la tanda 7 y apunta a este informe. | Criterios de cierre aprobados. |

**Clases y contratos.** Dos clases Java de pruebas nuevas y cero tipos de producción nuevos o modificados. Se reutilizaron **25 tipos Java principales**, contando los `record`:

| Grupo | Cantidad | Tipos reutilizados |
| --- | ---: | --- |
| Controladores | 5 | `ComboController`, `ComboImageController`, `PublicComboController`, `ProductImageController` y `PublicProductController`. |
| Servicios | 5 | `ComboService`, `ComboImageService`, `PublicComboService`, `ProductImageService` y `PublicProductService`. |
| DTOs | 11 | `ComboWriteRequest`, `ComboPublicationRequest`, `ComboResponse`, `ComboPageResponse`, `ComboImageOrderRequest`, `ComboImageResponse`, `PublicComboPageResponse`, `PublicComboSummaryResponse`, `PublicComboDetailResponse`, `ProductImageResponse` y `PublicProductDetailResponse`. |
| Procesamiento y almacenamiento | 4 | `ImageProcessor`, `ProductImageUrlService`, `S3ImageStorage` y `ComboImageCleanupJob`. |

La separación entre ejecutores aplica responsabilidad única. El navegador local comprueba la interacción y la persistencia, mientras el ejecutor de staging ejercita el almacenamiento efectivo. `ComboBrowserIT` sustituye únicamente el bean del almacenamiento de objetos y conserva el procesado y el job reales, aprovechando la separación de dependencias existente. Dos recorridos explícitos alcanzan para el alcance actual. Se justificaría extraer un ejecutor común si otro recorrido integrado necesitara mantener las mismas fixtures y comprobaciones.

### Volumen del cambio

Diff atribuido a la tanda, incluidos los archivos nuevos y excluido este informe.

| Grupo | Agregadas | Eliminadas |
| --- | ---: | ---: |
| Código de aplicación | 0 | 0 |
| Pruebas | 676 | 0 |
| Documentación | 22 | 1 |
| Configuración y migraciones | 0 | 0 |
| **Total** | **698** | **1** |

## Entorno y pruebas ejecutadas

Windows 11, Java 21.0.7, Maven 3.9.16, Spring Boot 4.1.0, Docker Desktop 29.3.1, Testcontainers 2.0.5, contenedor `mysql:8.4` y Flyway hasta V18. Frontend con Node 22.19.0, npm 10.9.3, Vite 7.3.7, Vitest 5.1.0, Playwright 1.63.0 y Edge 158.0.4370.33. Las pruebas con contenedores se ejecutaron con acceso autorizado al motor de Docker Desktop.

### Comandos reproducibles

Desde `Backend/spring-starter`, con `JAVA_HOME` apuntando a Java 21 y Docker accesible. En esta corrida se usó el agente Byte Buddy 1.18.10 de la caché Maven como parámetro de Surefire.

```powershell
$env:METRICS_ENABLED = 'false'
$env:COMBOS_BROWSER_CHANNEL = 'msedge'
$comboAgent = "-DargLine=-javaagent:${env:USERPROFILE}/.m2/repository/net/bytebuddy/byte-buddy-agent/1.18.10/byte-buddy-agent-1.18.10.jar"
.\mvnw.cmd $comboAgent '-Dtest=ComboBrowserIT' test
.\mvnw.cmd $comboAgent '-Dtest=ComboHttpTest,ComboImageHttpTest,ComboPublicationHttpTest,ComboPersistenceMySqlTest,ComboImageMySqlTest,ComboPublicationMySqlTest,ProductImageMySqlIT' test
.\mvnw.cmd $comboAgent test
.\mvnw.cmd $comboAgent package
.\mvnw.cmd '-DskipTests' package
```

Para staging, usar el perfil o entorno AWS local de prueba. Si corresponde, definir `AWS_PROFILE` con su alias. Desde el backend:

```powershell
.\mvnw.cmd '-Dtest=ComboImageStagingIT' '-DcombosStaging=true' test
```

Desde `Frontend/react-starter`:

```powershell
npm.cmd test
npm.cmd run lint
npm.cmd run build
```

Los informes individuales de Maven quedan en `Backend/spring-starter/target/surefire-reports`. Los logs de esta corrida que separan cada comando son `combos-browser-run.log`, `combos-directed-configured.log`, `combos-regression-test-configured.log`, `combos-regression-package-configured.log`, `combos-package-artifact.log`, `combos-staging-run.log` y `combos-staging-retry.log`, dentro de `Backend/spring-starter/target`.

### Resultados de ejecución

| Categoría | Casos y evidencia | Resultado |
| --- | --- | --- |
| Navegador y autorización local | `ComboBrowserIT`. El personal `USER` crea el borrador. El comprador anónimo comprueba visibilidad, portada, orden en Inicio y retiro. La segunda escritura WebP falla con `503` y la UI permite reconsultar y reintentar. | **PASS** · 1 de 1 |
| Carrito y presupuesto | Dentro de `ComboBrowserIT`. Carrito anterior con tres unidades del producto, dos unidades del combo con el mismo ID, total orientativo de ARS 3.500 a ARS 4.500, dos destinos WhatsApp interceptados con el texto esperado y bloqueo por pausa hasta quitar la línea. | **PASS** |
| Persistencia y limpieza local | Dentro de `ComboBrowserIT`. Reactivación antes de otra campaña, eliminación de las dos fichas y sus filas, tres operaciones completas y una carga incierta con recontrol agendado. El producto siguió visible con su precio de ARS 500, su galería y sus dos objetos WebP. | **PASS** |
| Integración HTTP y seguridad | `ComboHttpTest` (6), `ComboImageHttpTest` (7) y `ComboPublicationHttpTest` (16). CRUD, fotos, lectura pública y controles de roles, sesión y CSRF. | **PASS** · 29 de 29 |
| Integración MySQL y concurrencia | `ComboPersistenceMySqlTest` (4), `ComboImageMySqlTest` (6), `ComboPublicationMySqlTest` (4) y `ProductImageMySqlIT` (2). Esquema, recuperación y carreras de combos y regresión de galería de productos. | **PASS** · 16 de 16 |
| Frontend unitario e integración de interfaz | `npm test`, 48 archivos. Incluye panel, galería, listado, ficha y carrito. | **PASS** · 475 de 475 |
| Calidad y compilación de frontend | `npm run lint` y `npm run build`. | **PASS** |
| Regresión completa de backend | `mvnw.cmd test`, con configuración explícita de métricas en el proceso. Las suites de combos pasaron. Falló `MetricsConfigurationTest.productionDefaultsLeaveCaptureOffWithoutAKey`. | **FAIL** · 768 aprobados, 1 fallo, 0 errores y 0 omitidos |
| Empaquetado de backend con suite | `mvnw.cmd package`. Reprodujo el fallo de configuración de métricas y se detuvo en Surefire. | **FAIL** · 768 aprobados, 1 fallo, 0 errores y 0 omitidos |
| Generación del artefacto | `mvnw.cmd -DskipTests package`. Generó `target/spring-starter-0.0.1-SNAPSHOT.jar`. Se inspeccionaron los controladores de combos y las migraciones V17 y V18 dentro del JAR. | **PASS** |
| AWS de staging | `ComboImageStagingIT`. El SDK no pudo resolver credenciales del perfil predeterminado ni de otra fuente disponible. El flujo se detuvo antes de la primera escritura. | **ERROR** · 1 de 1 con error en cada uno de los dos intentos |

## Incidentes

### INC-COMBO-15 · Aserción del mensaje de almacenamiento

- **Contexto, prueba y esperado** · `ComboBrowserIT` debía mostrar el error del almacenamiento y bloquear la carga hasta consultar el estado. La primera aserción buscaba la palabra «almacenamiento».
- **Obtenido y causa** · La API devolvió el `503` esperado y la interfaz mostró «No se pudo almacenar la imagen». El patrón de la prueba no coincidía con ese contrato vigente.
- **Clasificación y resolución** · Defecto del test. Se ajustó la aserción al mensaje real y se conservó la comprobación del estado HTTP.
- **Cambios y resultado posterior** · Test sí. Producción, configuración y migraciones, cero cambios. **PASS** en la corrida completa final.
- **Riesgo o aprendizaje** · El paso verifica la alerta del panel y la recuperación observable.

### INC-COMBO-16 · Selector de carga de la segunda foto

- **Contexto, prueba y esperado** · `ComboBrowserIT` debía cargar una segunda foto después del reintento.
- **Obtenido y causa** · Playwright encontró «Subir imagen» y el control de orden «Subir imagen a posición 0» porque el selector permitía coincidencia parcial.
- **Clasificación y resolución** · Defecto del test. Se configuró coincidencia exacta para el control de carga.
- **Cambios y resultado posterior** · Test sí. Producción, configuración y migraciones, cero cambios. **PASS** en la corrida completa final.
- **Riesgo o aprendizaje** · Los controles de carga y orden comparten palabras en su nombre accesible.

### INC-COMBO-17 · Configuración de métricas durante la regresión

- **Contexto, prueba y esperado** · La primera corrida dirigida debía iniciar los contextos Spring y ejecutar 45 casos HTTP y MySQL.
- **Obtenido y causa** · Los 45 casos terminaron con error de inicialización. El valor predeterminado de `METRICS_ENABLED` es `true` y exige una clave de arranque válida. El proceso carecía de esa configuración. La contradicción del valor predeterminado ya se había registrado en la [tanda 3](resultado-tanda-3-combos.md#inc-combo-13--configuración-por-defecto-de-métricas).
- **Clasificación y resolución** · Entorno y configuración preexistente. Se interrumpió el intento de regresión sin configuración y se reiniciaron las corridas con `METRICS_ENABLED=false` en el proceso Maven. Los tests de captura que declaran su propia configuración conservan sus parámetros.
- **Cambios y resultado posterior** · Se cambió el entorno del comando. Código productivo, tests existentes, archivos de configuración y migraciones, cero cambios. La suite dirigida repetida dio **PASS**, 45 de 45. La regresión completa reprodujo el **FAIL** preexistente en `MetricsConfigurationTest.productionDefaultsLeaveCaptureOffWithoutAKey`. Ese caso reemplaza las propiedades de entorno y de sistema para comprobar el comportamiento sin variables. Espera arrancar con captura desactivada y obtiene un error de validación porque la captura está habilitada sin clave.
- **Riesgo o aprendizaje** · Las suites que cargan configuración general necesitan un valor explícito de métricas en un entorno de pruebas sin clave.

### INC-COMBO-18 · Credenciales de AWS de staging

- **Contexto, prueba y esperado** · `ComboImageStagingIT` debía resolver el acceso AWS del Sprint 3 y comprobar escritura, lectura, entrega y limpieza de las fotos sintéticas.
- **Obtenido y causa** · `SdkClientException` en `DefaultCredentialsProvider.resolveCredentials`. El perfil predeterminado y las demás fuentes de la cadena no tenían credenciales disponibles para este proceso. El guard de credenciales corrió antes de crear las fichas o escribir en S3.
- **Clasificación y resolución** · Entorno. La prueba queda lista para repetir con acceso local de staging.
- **Cambios y resultado posterior** · Código productivo, tests, configuración y migraciones, cero cambios como resolución del incidente. El segundo intento, el 24 de noviembre, devolvió el mismo error de credenciales. **PENDIENTE** con acceso AWS disponible.
- **Riesgo o aprendizaje** · La entrega real, los permisos sobre las claves de combos y la limpieza en AWS todavía requieren la corrida autorizada.

### INC-COMBO-19 · Cierre de la JVM de Surefire

- **Contexto, prueba y esperado** · Al terminar la regresión completa Maven esperaba que la JVM de prueba cerrara normalmente tras ejecutar los casos.
- **Obtenido y causa** · Surefire forzó el cierre después de esperar 30 segundos tras `System.exit(0)` tanto en `test` como en `package`. Los logs informaron los resultados de los 769 casos en cada corrida. Se desconoce qué mantuvo abierta la JVM. El mismo síntoma se registró en la [tanda 3](resultado-tanda-3-combos.md#inc-combo-14--cierre-forzado-de-la-jvm-de-surefire).
- **Clasificación y resolución** · Infraestructura de pruebas, causa de fondo pendiente. Se conservaron los resultados reportados.
- **Cambios y resultado posterior** · Código productivo, tests, configuración y migraciones, cero cambios. **PENDIENTE** para el cierre normal de la JVM en la suite completa.
- **Riesgo o aprendizaje** · El cierre forzado alarga la corrida y dificulta distinguir un problema de cierre de un fallo funcional en el diagnóstico de CI.

## Pruebas faltantes, riesgos y cierre

| Comprobación pendiente | Motivo | Riesgo e impacto | Próxima verificación |
| --- | --- | --- | --- |
| Escritura, entrega y retiro de las fotos de combos en staging | El SDK no encontró credenciales. | Una diferencia de permisos, origen o caché podría impedir publicar, servir o limpiar fotos en el entorno de destino. | Repetir `ComboImageStagingIT` con el perfil o entorno de staging. |
| Regresión verde de la configuración de métricas | El valor predeterminado habilita captura y la prueba espera que esté desactivada. | El backend puede fallar al iniciar si un entorno omite la configuración de métricas. | Resolver la configuración por defecto en una tarea de métricas y repetir la suite. |

**Decisiones pendientes descubiertas.** Ninguna que afecte el contrato, la arquitectura o los permisos. La disponibilidad de credenciales es una precondición operativa.

- [x] Recorrido local con navegador, Spring HTTP y MySQL.
- [x] Fallo de almacenamiento reproducido y recuperado, con reconciliación final.
- [x] Carrito anterior, cantidades y consultas desde ficha y carrito mixto.
- [x] Retiro, reactivación y conservación del producto original.
- [x] Pruebas dirigidas de contratos, seguridad, persistencia y galería.
- [x] Suite, lint y build de frontend.
- [x] Regresión completa ejecutada y JAR generado en una corrida separada.
- [ ] Regresión y empaquetado verdes con la suite de pruebas.
- [ ] Escritura, entrega y limpieza verificadas en AWS de staging.

**Revisión prioritaria.** Revisar la inducción del fallo y la reconciliación de objetos de `ComboBrowserIT`, y la verificación del borrado limitado a las claves de la corrida en `ComboImageStagingIT`.
