# Resultado de la tanda T2 · Sesiones e interacciones en React

## Resultado de ejecución

**Estado** COMPLETA · 2026-11-18. Implementación y validación local de T2.

## Cambios realizados

- La captura se monta en el árbol público de React. La sesión se coordina con Web Locks y metadatos mínimos en almacenamiento compartido. El navegador confirma la cookie con el servidor, conserva la identidad de bootstrap ante pérdida de respuesta y aplica el corte de 30 minutos a partir de actividad real.
- El reloj se calibra con `serverNow`. Un salto de reloj descarta el instante incierto y, para una sesión vigente, permite recalibrar mediante confirmación sin adelantar la renovación de la cookie. Las vistas de ficha y de destinos válidos del catálogo se registran al mostrarse una carga correcta. La cola de vistas guarda en memoria hasta 100 eventos por pestaña y conserva la sesión, la identidad y el instante original en los reintentos. El backend deduplica cada producto o nodo y computa los padres de una subcategoría.
- Cada envío deliberado del buscador agrega una identidad en memoria, incluso con términos iguales. La consulta sale de inmediato y lleva las tres cabeceras acordadas si la sesión está confirmada. El backend registra el resultado real. Los reintentos de la consulta vigente conservan sus datos y una nueva consulta o navegación cancela la anterior.
- El cliente HTTP reutiliza CSRF con la opción `retryAuth: false`. La entrega de actividad al cerrar usa `keepalive` si ya está disponible el token. La captura queda aislada de la restauración y del cierre de sesión de autenticación.

## Diferencias respecto del plan

- Cuando el servidor rechaza el tiempo inicial con 400, React usa el `timestamp` disponible en el contrato de error para calibrar futuras acciones. El intento rechazado se descarta. Se agregaron las pruebas de navegador como un recorrido optativo de Playwright con Spring y MySQL aislado, siguiendo el patrón del repositorio.
- Para un filtro de catálogo, la respuesta de productos puede ser 200 con cero resultados aunque el filtro sea inexistente. La captura de destinos usa también el catálogo público para comprobar que el destino es válido. La decisión sobre el agregado sigue en T1.

## Tests ejecutados y exitosos

| Categoría | Comando y resultado | Comportamiento comprobado |
| --- | --- | --- |
| Unitarias y React dirigidas | `npm test -- src/metrics src/public/PublicPages.test.jsx src/public/publicService.test.js` · 53 pruebas exitosas en la primera repetición dirigida. | Corte de sesión, actividad tardía, recuperación y calibración, entrega con identidad estable, caducidad, cancelación, StrictMode, filtros y vistas correctas, historial, variantes y recorridos de presupuesto. |
| Frontend completo | `npm test -- --maxWorkers=2` · 402 pruebas exitosas en 43 archivos. | Regresión pública y administrativa, incluidos los cuatro casos que agotaron tiempo durante una ejecución con paralelismo predeterminado. |
| Estática y build | `npm run lint` y `npm run build` · ambos exitosos. | Análisis estático del frontend y compilación de producción. |
| Navegador y MySQL | `mvnw.cmd -Dtest=MetricsBrowserIT test` · exitoso en Edge, Firefox y WebKit. Una prueba de integración por motor, con cero errores, fallos u omisiones. | Dos pestañas, cookie, reapertura, pérdida de respuestas de bootstrap y confirmación, búsquedas con y sin resultados, deduplicación de jerarquía, catálogo funcional con métricas degradadas y continuidad para los tres roles. |

El recorrido de navegador inicia una instancia aislada de MySQL 8.4, aplica Flyway y habilita captura únicamente en esa base. Ejecutar desde `Backend/spring-starter` con Java 21, Docker y dependencias de frontend. Seleccionar el motor con `METRICS_BROWSER=edge`, `firefox` o `webkit`. Para instalaciones de Playwright en un directorio distinto del predeterminado, usar el mismo `PLAYWRIGHT_BROWSERS_PATH` al instalar y ejecutar. El ejecutor falla si el navegador o MySQL no están disponibles.

Las aserciones de MySQL comprueban cinco inicios entre los contextos del recorrido, cuatro sesiones que vieron la ficha, cuatro nodos de categoría con un incremento cada uno y tres búsquedas deliberadas, una vacía. El proxy devuelve 503 después de una respuesta exitosa de Spring para comprobar el reintento poscommit con el mismo ID.

## Tests fallidos e incidentes

### INC-T2-01 · Timeouts en regresión administrativa

- **Contexto y tests** Dos ejecuciones completas con trabajo concurrente. Expiraron los casos de edición de clave desconocida en `CategoryManagementPage` y del límite de 160 caracteres en `CharacteristicForm`. En la segunda, también los casos de confirmación tras cambiar la contraseña y de acceso bloqueado hasta confirmar MFA.
- **Esperado y obtenido** Los flujos debían terminar con sus aserciones previas. Vitest agotó 5000 ms en cada caso. La primera ejecución completó 381 de 383 pruebas y la segunda 398 de 402.
- **Clasificación y causa** Entorno, con contención probable por trabajo concurrente. Los dos casos habían pasado en la línea base. Causa exacta sin confirmar.
- **Resolución** Repetir la suite completa con dos workers.
- **Código productivo modificado** no · **Tests modificados** no · **Configuración o migraciones modificadas** no.
- **Resultado posterior** PASS, 402 pruebas ejecutadas con dos workers.
- **Riesgo** El paralelismo del entorno puede provocar timeouts de UI en ejecuciones con carga.

### INC-T2-02 · Aserción de caducidad de la cola

- **Contexto y test** Caso unitario de capacidad, concurrencia, timeout y ventana de entrega.
- **Esperado y obtenido** El test inicial asumía que solo el primer elemento haría intentos. Otro elemento entró antes del vencimiento porque el primero ya no tenía tiempo para su siguiente espera.
- **Clasificación y causa** Defecto del test. Agotar los reintentos de una entrada permite procesar otra con tiempo disponible.
- **Resolución** Verificar capacidad, cancelación de cada intento y que todas las peticiones comiencen antes de la caducidad.
- **Código productivo modificado** no · **Tests modificados** sí · **Configuración o migraciones modificadas** no.
- **Resultado posterior** PASS en la repetición dirigida.
- **Aprendizaje** El presupuesto se aplica por acción desde su instante original.

### INC-T2-03 · Sincronización y conteo de transporte en Edge

- **Contexto y test** Primeras ejecuciones de `MetricsBrowserIT` al cambiar la variante y verificar dos envíos iguales.
- **Esperado y obtenido** El radio debía quedar seleccionado al actualizarse la URL. La verificación inmediata ocurrió antes de observar la nueva selección. En otra repetición, dos acciones generaron tres solicitudes identificadas porque una identidad se repitió.
- **Clasificación y causa** Defectos del test. La selección controlada depende de que confirme la navegación de React. El contrato permite repetir transporte con el mismo ID.
- **Resolución** Esperar la URL y el radio seleccionado. Contar IDs distintos y comprobar el agregado persistido.
- **Código productivo modificado** no · **Tests modificados** sí · **Configuración o migraciones modificadas** no.
- **Resultado posterior** PASS en Edge.
- **Aprendizaje** La unidad de deduplicación de búsqueda es la acción, con independencia del número de peticiones.

### INC-T2-04 · Reintento de CSRF antes de la confirmación en Firefox

- **Contexto y test** Escenario de bloqueo de `GLG_METRICS` en `MetricsBrowserIT`.
- **Esperado y obtenido** El navegador debía recibir 409 al confirmar sin cookie y conservar el catálogo. Se obtuvo el 409 precedido por dos POST de resolución, con una respuesta CSRF 403 y una resolución 200.
- **Clasificación y causa** Defecto del test. El conteo de peticiones olvidaba la única repetición que permite el cliente HTTP al renovar CSRF.
- **Resolución** Comprobar una identidad de bootstrap, ningún nuevo intento tras el 409 y navegación disponible.
- **Código productivo modificado** no · **Tests modificados** sí · **Configuración o migraciones modificadas** no.
- **Resultado posterior** PASS en Firefox.
- **Riesgo** El reintento válido puede hacer visible más de una petición de transporte.

### INC-T2-05 · Representación de SameSite en WebKit para Windows

- **Contexto y test** Inspección de la cookie compartida con `browserContext.cookies()`.
- **Esperado y obtenido** El inspector devolvió `SameSite=None` donde el test esperaba `Lax`. La cookie estaba presente con la ruta y el atributo `HttpOnly` esperados.
- **Clasificación y causa** Diferencia de observación en el entorno de prueba. La representación del inspector no basta para acreditar la cabecera recibida.
- **Resolución** Comprobar `SameSite=Lax`, `Max-Age=2400`, ruta y ausencia de `Domain` en la cabecera HTTP. Mantener la comprobación de almacenamiento y uso real de cookie.
- **Código productivo modificado** no · **Tests modificados** sí · **Configuración o migraciones modificadas** no.
- **Resultado posterior** PASS de cabecera y uso same-origin en WebKit.
- **Riesgo** La prueba same-origin no certifica el tratamiento de terceros en Safari ni en otros entornos WebKit.

### INC-T2-06 · ESLint en callbacks del navegador

- **Contexto y test** La primera pasada de `npm run lint` con el escenario de visibilidad agregó referencias a `window`, `document` y `location` dentro de callbacks de Playwright.
- **Esperado y obtenido** ESLint debía terminar limpio. Reportó cinco referencias `no-undef` porque el archivo de pruebas usa los globales de Node.
- **Clasificación y causa** Defecto del test. Los callbacks se evalúan en el navegador mientras el archivo se analiza como Node.
- **Resolución** Referenciar esos objetos mediante `globalThis` dentro de los callbacks.
- **Código productivo modificado** no · **Tests modificados** sí · **Configuración o migraciones modificadas** no.
- **Resultado posterior** PASS en lint y build.
- **Aprendizaje** Los callbacks del navegador deben ser autocontenidos.

### INC-T2-07 · El simulador de red de WebKit alteró la prueba de CSRF

- **Contexto y test** La primera simulación de pérdida de bootstrap copiaba las cabeceras del navegador para reenviar la petición con Node al servidor.
- **Esperado y obtenido** Spring debía completar el bootstrap antes de descartar la respuesta. En WebKit recibió dos POST reconstruidos y respondió 403 a ambos. La prueba quedó esperando la respuesta exitosa hasta el timeout exterior.
- **Clasificación y causa** Defecto del entorno de prueba. El reenvío reconstruido no reprodujo el transporte de credenciales del navegador durante la restauración de CSRF.
- **Resolución** El proxy de Vite sustituye la respuesta exitosa de Spring por un 503 o elimina solo la cookie de métricas según el escenario. Las peticiones y sus credenciales son las del navegador. La espera tiene una aserción acotada y Java captura la salida de Playwright sin escribir al canal nativo de Surefire.
- **Código productivo modificado** no · **Tests modificados** sí · **Configuración o migraciones modificadas** solo proxy del ejecutor de pruebas.
- **Resultado posterior** PASS de recuperación poscommit en WebKit.
- **Aprendizaje** Los fallos poscommit se inducen después de la petición real para conservar la validación de cookies y CSRF.

### INC-T2-08 · Sincronización y visibilidad de los reintentos en navegador

- **Contexto y tests** Primera repetición con fallos inducidos en el proxy, usando un corte de conexión tras la respuesta de Spring.
- **Esperado y obtenido** En Edge, Spring recibió dos confirmaciones exitosas, mientras Playwright notificó una petición de confirmación. Firefox observó una petición de búsqueda al interrumpir la respuesta y esperaba dos.
- **Clasificación y causa** Defectos del test. Un corte TCP también permite reintentos de transporte que el navegador no expone como una nueva petición a Playwright.
- **Resolución** Esperar a que el coordinador libere el Web Lock al reabrir y comprobar cada identidad en su petición. Sustituir el éxito de Spring por un 503 visible para React, lo que permite comprobar el reintento de aplicación y su identidad.
- **Código productivo modificado** no · **Tests modificados** sí · **Configuración o migraciones modificadas** solo proxy del ejecutor de pruebas.
- **Resultado posterior** PASS en Edge, Firefox y WebKit.
- **Aprendizaje** Sincronizar con el consumidor de la confirmación y verificar el agregado en MySQL.

### INC-T2-09 · Consulta extra al repetir el mismo término

- **Contexto y test** WebKit registró tres GET de productos durante dos envíos deliberados iguales. La primera petición del segundo envío llegó sin cabeceras.
- **Esperado y obtenido** La nueva consulta debía salir con la identidad de la segunda acción. Antes de que el router confirmara el nuevo destino, el estado de React llegó a renderizar el catálogo con el envío nuevo y la ubicación anterior.
- **Clasificación y causa** Defecto de implementación. Los estados de la acción y de la navegación podían confirmarse en momentos distintos.
- **Resolución** Mantener la acción pendiente en una referencia de memoria y consumirla al confirmar la ubicación de destino. El efecto conserva el comportamiento de reintento y de cancelación asociado a esa navegación. La regresión de React comprueba que las peticiones de ambos envíos llevan identidad.
- **Código productivo modificado** sí · **Tests modificados** sí · **Configuración o migraciones modificadas** no.
- **Resultado posterior** PASS en Edge, Firefox, WebKit y la suite React de 402 pruebas tras el cambio.
- **Aprendizaje** Una navegación al mismo URL tiene una identidad propia. El catálogo puede usarla para asociar el envío vigente.

## Tests faltantes y riesgos residuales

- La visibilidad se cambia de forma controlada en navegador headless. En este entorno, Edge informó ambas pestañas visibles. Se verifica la respuesta de React al estado oculto y el uso de una interacción real al volver a mostrarse. Queda sin verificar el ocultamiento del sistema operativo en una sesión con interfaz visible.
- El corte exacto y la entrega tardía se prueban con reloj controlado. El uso de una referencia original tras rotar la cookie se cubre por capas entre la cola y las pruebas ya registradas en T1. El impacto residual es subregistro de vistas si la entrega se agota durante una suspensión, pérdida de conectividad o cierre. Probar suspensión y red intermitente en la verificación integral de T5.
- El proxy, HTTPS, cookie `Secure`, logs de infraestructura y compatibilidad en dispositivos de destino requieren T5. La limpieza, el historial de dimensiones y el panel pertenecen a las tandas posteriores. Durante T2 la captura se habilitó únicamente en las bases de prueba.

## Decisiones pendientes descubiertas

Ninguna decisión funcional o arquitectónica nueva.

## Archivos modificados

- `Frontend/react-starter/src/metrics/` con proveedor, sesión, transporte, cola, hooks y tests.
- `PublicLayout.jsx`, `CatalogPage.jsx`, `ProductDetailPage.jsx`, `publicService.js`, `endpoints.js` y `apiClient.js`, con pruebas relacionadas.
- `Frontend/react-starter/e2e/metrics-interactions.mjs` y `MetricsBrowserIT.java` para la integración de navegador, HTTP y MySQL.
- Este informe y el resultado de T2 en el plan vivo.

## Checklist de cierre

- [x] Casos de sesión, acciones repetidas y StrictMode aprobados en la suite dirigida.
- [x] Dos pestañas comprobadas en navegador real con Edge.
- [x] Búsqueda, carrito y WhatsApp verificados en la suite dirigida y en los escenarios de navegador aplicables.
- [x] `npm test`, `npm run lint` y `npm run build` registrados. Regresión completa aprobada con dos workers y matriz local aprobada.
- [x] Incidentes y riesgos registrados.

Antes de aprobar T3, revisar los conteos persistidos del recorrido y confirmar que el subregistro residual y las verificaciones pendientes de T5 quedaron contemplados.
