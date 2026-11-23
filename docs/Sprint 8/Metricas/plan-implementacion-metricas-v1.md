# Métricas del ecommerce V1 — Contrato y plan de implementación

Fecha de preparación: 2026-11-13.

Actualización de acuerdos: 2026-11-18. D01 y D02 definidas a nivel funcional; D03 eliminada al incluir personal autenticado. Esta actualización documental no ejecuta T0 ni las tandas posteriores.

**Estado de T3** COMPLETA desde el 2026-11-20, con validación local de backend y MySQL. [Informe de T3](resultado-tanda-3.md)

**Registro al cierre de T1** T0 y T1 se completaron el 2026-11-18. El contrato técnico se cierra en §6.1. La validación de T1 abarcó persistencia e ingestión de backend. Las menciones a detalles pendientes en T0 describen la planificación original y se resuelven en §6.1. [Resultado de T0](resultado-tanda-0.md) · [Resultado de T1](resultado-tanda-1.md)

Fuentes: [prompt de planificación](../../../PROMPT_GENERAR_PLAN_IMPLEMENTACION.md), [guía del repositorio](../../../AGENTS.md), [modelo inicial](../../modelo-inicial.md), código inspeccionado y decisiones acordadas con el responsable del proyecto. Las decisiones funcionales de este documento actualizan el alcance de métricas del modelo inicial. Los nombres de componentes nuevos y sus métodos se marcan como propuestos.

## 1. Objetivo, alcance e impacto

Conocer qué busca el público, qué productos y categorías visita y cuándo inicia sus sesiones. Arquitectura acordada:

```text
React detecta la interacción
  → Spring valida y evita duplicados
    → MySQL actualiza agregados y permite consultarlos
      → panel administrativo con filtros por período

Búsqueda deliberada: React identifica el envío
  → Spring consulta catálogo y delega el resultado real al servicio de métricas
    → MySQL registra una vez por acción, sin bloquear resultados si falla la captura
```

Impacto medio: instrumentación de recorridos públicos, módulo backend, migraciones y panel nuevos. El esfuerzo principal es asegurar la semántica de los conteos, la concurrencia y la integración. No se estiman jornadas sin resolver las decisiones técnicas pendientes.

**Incluido:** búsquedas y búsquedas sin resultados; fichas de productos; categorías y sus dos niveles de subcategorías; sesiones iniciadas por hora y día de la semana; panel protegido; conservación y limpieza; pruebas integrales acotadas.

**Excluido:** ofertas y conversiones, clics de WhatsApp, agregados al carrito, pagos, pedidos, auditoría de empleados, visitantes únicos entre dispositivos, duración de visitas, exportación CSV, listados completos paginados de estadísticas, protección exhaustiva contra bots y recuperación persistente de eventos offline. El carrito y WhatsApp son recorridos de regresión, no fuentes de nuevas métricas.

No se utilizarán triggers para detectar interacciones. No se incorporará un servicio externo de analítica. El fallo de medición no debe impedir navegar, buscar ni consultar por WhatsApp.

## 2. Contrato funcional acordado

### 2.1 Sesiones de navegación

- Sesión distinta de la sesión de autenticación. Identificación aleatoria, sin usar email, ID de empleado ni huellas del dispositivo como identidad del visitante.
- Cookie de métricas independiente de autenticación, compartida por pestañas del mismo navegador y origen, con estado temporal en servidor. Navegadores, perfiles y dispositivos diferentes no se unifican, aunque pertenezcan a la misma persona.
- Nueva sesión después de **30 minutos sin actividad**. Cerrar y reabrir antes del vencimiento conserva la sesión cuando el almacenamiento del navegador sigue disponible.
- Navegar, buscar o interactuar con la página visible constituye actividad. Una pestaña abierta e inactiva no prolonga la sesión. T0 precisará la coordinación y comunicación de esta actividad según D01.
- Si el navegador bloquea la cookie de métricas o no puede mantenerla de forma fiable, omitir la captura sin impedir navegar. No crear una sesión nueva por cada petición como alternativa.
- Iniciar o cerrar sesión de autenticación no reinicia la sesión de métricas ni interrumpe la captura pública; se conserva la regla de 30 minutos sin actividad.
- Cada sesión suma un inicio. Las gráficas de horas y días atribuyen ese inicio al momento en que comenzó, en `America/Buenos_Aires`; no miden permanencia ni personas simultáneamente conectadas.
- Una sesión que atraviesa medianoche no se reinicia por el cambio de fecha. Puede visitar entidades nuevas al día siguiente; el inicio se mantiene en su fecha original.
- Las rutas administrativas y de autenticación no inician sesiones públicas. Las páginas públicas de ofertas pueden formar parte de una sesión, pero no generan métricas específicas de ofertas.

### 2.2 Productos

- Registrar una ficha cuando su carga termina correctamente y se muestra al visitante.
- Cada producto suma como máximo **una vez por sesión**, independientemente de la variante elegida, recargas o regresos.
- Consultar datos para refrescar el carrito, cargar relacionados o dibujar tarjetas no equivale a visitar una ficha. No contar errores de carga ni fichas inexistentes.
- Etiqueta precisa del panel: **sesiones que visitaron el producto**. No llamarlo cantidad total de aperturas ni personas únicas.
- La visita se atribuye al día de la primera vista de ese producto en la sesión. Si vuelve a verlo después de medianoche dentro de la misma sesión, no suma de nuevo.

### 2.3 Categorías y subcategorías

- Registrar navegación al catálogo filtrado por un destino válido, después de una carga exitosa, incluso con cero productos. Abrir un menú sin navegar no cuenta.
- Cada nodo suma como máximo una vez por sesión. Paginar, recargar o cambiar otro filtro manteniendo el mismo destino no vuelve a sumar.
- Visitar una subcategoría registra **el destino y sus padres**. Ejemplo: Construcción → Cementos → Cemento blanco registra los tres nodos, salvo los ya vistos en esa sesión.
- Visitar dos hijos del mismo padre en una sesión suma una visita a cada hijo y una sola al padre. Debe deduplicarse cada nodo, no solamente el destino del evento.
- Abrir un producto directamente no registra visitas de categoría. El catálogo general sin categoría elegida tampoco inventa un destino.
- Presentar los niveles por separado. No sumar padres e hijos como si fueran visitas independientes.

### 2.4 Búsquedas

- Contar **cada envío deliberado del formulario del buscador** cuando el servidor resuelve correctamente la consulta, aunque la respuesta se pierda y no llegue al navegador. Un resultado vacío cuenta como búsqueda y como búsqueda sin resultados; una consulta fallida no cuenta.
- El flujo backend delega el registro a un servicio nuevo de métricas con el término y el resultado real de esa misma consulta. `PublicProductPageResponse` sigue siendo un DTO sin responsabilidades de ejecución. No exigir comprobante del navegador ni repetir la consulta para verificar el resultado.
- Un fallo del registro de métricas no debe hacer fallar la búsqueda ni impedir devolver sus resultados. Se acepta subregistro si falla la captura.
- Enviar dos veces el mismo término cuenta dos búsquedas. Reintentos técnicos de la misma acción no duplican.
- Entrar por `/catalog?q=cemento`, recargar, volver con el historial, paginar o cambiar filtros no cuenta como nuevo envío del buscador.
- La acción debe conservar una identidad propia: enviar de nuevo un término idéntico puede dejar la URL sin cambios y aun así constituye otra búsqueda. No depender exclusivamente del efecto que observa la URL.
- No registrar el formulario vacío. Mantener la frase completa: `cemento blanco`, no una búsqueda por cada palabra.
- Normalización para métricas: recortar extremos, colapsar espacios, unificar mayúsculas y tildes. Preservar `ñ` distinta de `n`. No agrupar sinónimos, plurales ni errores de escritura.
- Esta normalización no cambia silenciosamente cómo busca el catálogo actual. `HORMIGÓN` y `hormigon` comparten grupo estadístico aunque la consulta original conserve su texto.
- El ranking general muestra cantidades; el ranking sin resultados ordena por cantidad de búsquedas vacías. Una búsqueda vacía pertenece a ambos conjuntos, no se agrega nuevamente al total general.
- Resultado confiable obtenido en el servidor según D02; T0 precisará transporte del identificador de envío, límites del texto y tratamiento de reintentos, sin registrar indiscriminadamente todos los GET del catálogo.

### 2.5 Inclusión del personal y acceso

- Contar toda navegación por secciones públicas, incluidas cuentas autenticadas `USER`, `ADMIN` y `SUPER_ADMIN`. Administración y autenticación siguen fuera de captura.
- No asociar la sesión de métricas a cuentas ni agregar exclusiones por IP o configuración manual del navegador. El panel representa uso público del sitio, incluido el personal, no exclusivamente compradores.
- No esperar la restauración de autenticación para medir. Login, logout y fallos de autenticación no cambian la elegibilidad de captura ni reinician la sesión de métricas.
- Incluir un ajuste acotado de seguridad: credenciales de acceso vencidas, inválidas o sesiones revocadas permiten continuar como anónimo en las rutas públicas de catálogo y métricas expresamente seleccionadas en T0. No omitir globalmente la autenticación ni convertir errores internos arbitrarios en anonimato.
- Mantener protegidas las rutas privadas y conservar CSRF donde corresponda. La captura de métricas no borra cookies de autenticación ni dispara refresh/logout; la renovación sigue siendo responsabilidad del flujo de autenticación.
- Reportes disponibles únicamente para `ADMIN` y `SUPER_ADMIN`, con control tanto de ruta frontend como de API. Un `USER` no puede leerlos mediante llamadas directas.

### 2.6 Períodos y conservación

- Zona de negocio: **`America/Buenos_Aires`**. Convertir límites a instantes en backend; no depender de la zona horaria del servidor o navegador.
- Accesos rápidos: últimos **7 días, 30 días, 6 meses y 12 meses**. Predeterminado: últimos 30 días. También fechas desde/hasta.
- Los períodos incluyen el día actual hasta el momento de consulta. Para concretar el calendario: 7 días comienza hoy menos 6 días; 30 días, hoy menos 29. Los períodos de meses terminan hoy y comienzan al día siguiente de la fecha obtenida al restar los meses, ajustando fin de mes con aritmética de calendario. Ejemplo al 13/11/2026: 6 meses = 14/05/2026–13/11/2026.
- El rango manual incluye ambos días; internamente usar intervalo `[inicio del primer día, inicio del día posterior al último)`. No aceptar rango invertido ni fechas futuras. Una fecha sin datos tiene cero, no un error.
- Conservar **12 meses de agregados**. El límite de conservación usa la misma regla que el acceso rápido de 12 meses; borrar fechas anteriores. No ofrecer fechas eliminadas como si fueran ceros observados.
- Informar inicio de captura, primer día conservado y rango efectivo. No reconstruir historia que nunca se registró. La configuración de inicio de captura no se reinicia al reiniciar el servidor.
- Guardar identificadores para deduplicar solo temporalmente, sin historial permanente por visitante. Su caducidad debe cubrir sesiones activas y reintentos: D01. No borrar marcas de una sesión aún activa solo por superar una antigüedad fija.

### 2.7 Historia del catálogo

- Agrupar por ID estable, con nombre actual o último conocido cuando la entidad se elimina.
- Conservar la jerarquía del momento de la visita: no trasladar estadísticas antiguas a otro padre ni borrarlas en cascada.
- Los agregados deben sobrevivir a bajas y borrados de entidades. El historial de dimensiones no debe impedir los borrados actualmente permitidos.
- La captura del último nombre conocido debe contemplar renombrar y borrar sin ninguna visita intermedia; no basta con guardar solamente el nombre de la última visita. El mapa técnico incluye los servicios de catálogo para esa responsabilidad.

### 2.8 Entrega y fallos

- Para eventos enviados desde el navegador, reintentar en segundo plano hasta **5 minutos desde la acción**, mientras permanezca abierta la página. Mantener la misma identidad y fecha del evento en todos los intentos. Las búsquedas se registran en el flujo backend según D02, sin un segundo envío de métricas desde React; los reintentos de su petición conservan el identificador de acción. T0 precisará su política de entrega sin duplicar contadores ni bloquear resultados por fallos de captura.
- Cola en memoria, no cola persistente offline. Cerrar o recargar puede perder pendientes. Un reintento no prolonga una sesión por sí mismo.
- No reintentar errores definitivos de validación o permisos. Para errores transitorios, aplicar espera limitada y respetar `Retry-After` sin superar la ventana acordada.
- Acotar tamaño de cola, cuerpo y tasa de recepción. Los valores y la estrategia de límites se fijan en T0; no afirmar que previenen toda manipulación.
- Respuesta perdida después del commit debe poder reintentarse sin volver a sumar. Marca de deduplicación y contadores deben confirmarse en la misma transacción.
- No mostrar alertas de métricas al comprador. Registrar fallos operativos sin textos completos de búsqueda ni identificadores de sesión en logs ordinarios.

### 2.9 Panel

- Nueva pantalla de métricas dentro de administración.
- Top 20 de términos, productos y categorías. Nube de frases y tabla con cantidades; ranking separado de términos sin resultados. Subcategorías al seleccionar su padre, hasta el segundo nivel existente.
- Total de sesiones iniciadas, 24 barras horarias y 7 barras por día de la semana, completando posiciones con cero. Orden de días: lunes a domingo.
- No interpretar la suma de rankings como cantidad de sesiones globales. Una sesión puede visitar varios productos y categorías.
- Sin exportación ni exploración paginada completa. Desempates estables propuestos: cantidad descendente y luego término normalizado o ID ascendente.
- Estados explícitos de carga, vacío y error. Un error no debe dibujarse como cero. Propuesta visual: HTML/CSS/SVG con tablas accesibles; no agregar una biblioteca de gráficos sin necesidad demostrada.

## 3. Estado actual comprobado y diferencias de diseño

Rutas abreviadas en los mapas: `FE = Frontend/react-starter`, `BE = Backend/spring-starter`, `JAVA = BE/src/main/java/com/ashenox/starter`. Todas las rutas se interpretan desde la raíz del repositorio.

**COMPROBADO EN EL CÓDIGO ACTUAL**

| Componente | Comportamiento observado |
| --- | --- |
| `FE/src/public/PublicLayout.jsx`, `search(event)` | Envía el buscador navegando a `/catalog?q=...`; no registra una búsqueda estadística. |
| `FE/src/public/CatalogPage.jsx`, efecto de carga y `updateParams(...)` | Solicita productos por URL, permite filtros y paginación; contempla subcategorías de dos niveles. |
| `FE/src/public/publicService.js`, `getPublicProducts(...)`, `getPublicProduct(...)` | Reutiliza `apiRequest(...)` con `retryAuth: false`. |
| `JAVA/catalog/product/controller/PublicProductController.java`, `list(...)`, `getById(...)` | Delega lectura en `PublicProductService`; no se observó captura de métricas. |
| `JAVA/catalog/product/service/PublicProductService.java`, `list(...)`, `getById(...)` | Lecturas transaccionales del catálogo. `PublicProductFilters.of(...)` aplica filtros y descendientes. |
| `FE/src/public/ProductDetailPage.jsx` | Carga ficha y relacionados; `requestQuote()` vuelve a consultar producto antes de WhatsApp. |
| `FE/src/public/CartPanel.jsx`, `refresh()`, `requestQuote()` | Consulta productos para actualizar líneas y enviar el presupuesto. No son vistas de fichas. |
| `FE/src/main.jsx` | `StrictMode`, `BrowserRouter` y `AuthProvider` envuelven la aplicación. |
| `FE/src/auth/context/AuthProvider.jsx` | Expone `status`, `user` y restauración de autenticación; ante error de restauración puede pasar a `anonymous`. |
| `FE/src/services/apiClient.js`, `apiRequest(...)`, `ensureCsrfToken(...)` | Cookies con credenciales, CSRF y lógica de reintentos de autenticación/CSRF. |
| `JAVA/security/config/SecurityConfig.java`, `filterChain(...)` | Configuración central de seguridad y CSRF que debe extenderse de forma acotada. |
| `FE/src/app/AppRouter.jsx`, `AppLayout.jsx` | Rutas y enlaces protegidos; suscripciones ya ejemplifica acceso `ADMIN`/`SUPER_ADMIN`. |
| `BE/src/main/resources/db/migration` | Migraciones existentes hasta V14 en la inspección; no se encontró almacenamiento de estas métricas. |

**COMPORTAMIENTO PROPUESTO**: todo el módulo de métricas, captura, deduplicación, agregados, limpieza y panel descritos aquí.

El modelo inicial propone métricas diarias y conteo de vistas, pero no resuelve sesiones, horas ni deduplicación por sesión. Este contrato conserva agregación permanente y la amplía con dimensión horaria para inicios de sesiones. Reemplaza el conteo de aperturas por sesiones que visitaron una entidad. No implementa las métricas de carrito/presupuesto del modelo inicial. El documento inicial contiene descripciones antiguas de subcategorías que conviven con la regla posterior de dos niveles; prevalecen el código inspeccionado y los dos niveles acordados aquí.

Pruebas existentes relacionadas: `FE/src/public/PublicPages.test.jsx`, `publicService.test.js`, `FE/src/services/apiClient.test.js`; `BE/src/test/java/com/ashenox/starter/catalog/product/PublicProductHttpTest.java`, `ProductSubcategoryHttpTest.java` y pruebas MySQL del catálogo. Hay infraestructura Playwright en `FE/e2e` para MFA y administración, no un recorrido de métricas. Algunas suites MySQL usan `disabledWithoutDocker = true`: una ejecución verde con omisiones no acredita MySQL.

Esta inspección no ejecutó esas suites ni midió su cobertura.

## 4. Mapa global antes y después

### Flujo actual: buscador hasta resultados

```mermaid
sequenceDiagram
    actor V as Visitante
    participant L as PublicLayout
    participant P as CatalogPage
    participant F as publicService
    participant C as PublicProductController
    participant S as PublicProductService
    participant R as ProductRepository
    participant DB as MySQL
    V->>L: search(event), término
    L->>P: navigate(/catalog?q=...)
    P->>F: getPublicProducts(params, signal)
    F->>C: apiRequest(GET productos)
    C->>S: list(page, size, q, filtros)
    S->>R: findAll(specification, pageable)
    R->>DB: Consultar catálogo
    DB-->>P: Página de productos y totalElements
    P-->>V: Mostrar resultados o vacío
    Note over P,DB: No hay registro estadístico observado
```

### Flujo objetivo: ficha y lectura del panel

Todos los participantes `Metrics*` y sus métodos son **PROPUESTOS**; no existen todavía. Los acuerdos de §6 orientan el diseño; T0 precisará el transporte definitivo.

```mermaid
sequenceDiagram
    actor V as Visitante
    participant P as ProductDetailPage
    participant M as MetricsProvider (propuesto)
    participant C as MetricsEventController (propuesto)
    participant S as MetricsIngestionService (propuesto)
    participant R as MetricsRepository (propuesto)
    participant DB as MySQL
    participant A as MetricsDashboardPage (propuesto)
    participant Q as MetricsReportController/Service (propuestos)
    V->>P: Abrir ficha
    P->>P: getPublicProduct(id), mostrar respuesta válida
    P->>M: trackProductView(productId)
    M->>M: Resolver sesión pública y eventId
    M->>C: ingest(evento, cookies y CSRF)
    C->>S: ingest(evento, sesión de métricas resuelta)
    S->>R: recordOnceAndIncrement(evento validado)
    R->>DB: Transacción: deduplicación y agregado
    alt Evento o producto/sesión ya registrado
        DB-->>C: Sin incremento adicional
    else Primera visita aceptada
        DB-->>C: Commit del contador
    end
    C-->>M: Confirmación
    Note over M,C: Fallo transitorio: reintentar el mismo evento ≤5 min
    A->>Q: summary(desde, hasta, padre), usuario autorizado
    Q->>R: querySummary(rango de negocio, límite 20)
    R->>DB: Sumas y rankings del período
    DB-->>A: Datos, fechas efectivas y cobertura
```

## 5. Contratos técnicos propuestos y persistencia

Esta sección es una propuesta de implementación, no una afirmación de código existente. Debe cerrarse en T0 para los mecanismos técnicos pendientes de §6. No cambiar las reglas de producto para simplificar la solución técnica.

### Interfaces

| Interfaz propuesta | Responsabilidad y datos mínimos |
| --- | --- |
| `MetricsProvider.trackProductView(productId)` | Registrar ficha exitosa; resolver sesión y evento sin depender del render repetido. |
| `MetricsProvider.trackCategoryView(categoryId, subcategoryId)` | Registrar destino; backend resuelve padres válidos. |
| `MetricsSearchService.recordSearch(...)` (propuesto) | Recibir desde el flujo backend el término y resultado real; deduplicar y registrar sin hacer fallar la búsqueda. |
| `metricsSession.resolveSession(activityAt)` / `touchActivity(...)` | Coordinación entre pestañas, caducidad y actividad real; cookie y estado servidor según D01; coordinación a precisar en T0. |
| `metricsService.sendEvent(event)` | Usar el cliente HTTP con CSRF y sin provocar refresh/logout por un fallo de analítica. |
| `POST /api/public/metrics/events` | Validar tipo, identidad, IDs, tiempos y deduplicación. Propuesta: 204 para aceptado o duplicado; errores convencionales 400/403/429/5xx según causa. |
| `GET /api/admin/metrics/summary?from=YYYY-MM-DD&to=YYYY-MM-DD&categoryId=...&subcategoryId=...` | Reporte restringido a ADMIN/SUPER_ADMIN. Validar jerarquía de filtros; no aceptar filtros arbitrarios de SQL. |

Evento mínimo propuesto: `eventId` aleatorio, identidad de sesión según D01, `type`, momento original y datos específicos del tipo. Tipos de negocio: inicio de sesión, ficha, destino de categoría y búsqueda. La búsqueda se registra internamente desde el flujo del catálogo, no acepta un resultado declarado mediante este endpoint de eventos. Los datos de actividad para mantener sesión no generan por sí solos un contador de negocio. No aceptar nombres, padres ni rol del visitante como autoridad del cliente. No almacenar URL completa ni texto del mensaje de WhatsApp.

El reporte devuelve zona, fecha de captura, cobertura conservada, rango efectivo, total de sesiones, 24 horas, 7 días y rankings con ID/término, nombre y cantidad. El backend agrega y limita; React presenta, no recalcula los totales de negocio a partir del top 20.

### Tablas conceptuales propuestas

| Tabla conceptual | Clave/datos y responsabilidad |
| --- | --- |
| `metric_search_daily` | Día + término normalizado; búsquedas y búsquedas sin resultados. |
| `metric_product_daily` | Día + producto; sesiones que visitaron la ficha. |
| `metric_category_daily` | Día + tipo/ID de nodo + ruta histórica; sesiones que visitaron ese nodo. Evitar claves únicas con NULL ambiguo. |
| `metric_session_hourly` | Día + hora local; cantidad de sesiones iniciadas. Día de semana se deriva de fecha. |
| `metric_catalog_dimension` | Tipo/ID, nombre actual o último conocido y marca de baja; sin cascadas destructivas hacia agregados. |
| `metric_capture_state` | Inicio real de captura y estado operativo persistente, separado de datos que caducan. |
| Estado temporal de sesiones, eventos y entidades vistas | Índices únicos de evento y `(sesión, tipo de entidad, ID)`; expiración ligada a actividad y ventana de reintento según D01, a precisar en T0. |

Los nombres SQL finales se cierran en T0. Nueva migración con la siguiente versión disponible al ejecutar, **no modificar V1–V14** ni asumir que V15 seguirá libre. Índices por fecha y dimensión; contadores de capacidad suficiente. Incrementos, marcas de entidad vista y deduplicación de evento deben ser atómicos. Una visita a hijo debe actualizar padre e hijo coherentemente o no actualizar ninguno.

Para nombres históricos, proponer un servicio de dimensiones llamado por las mutaciones de catálogo en su misma transacción; almacenar último nombre antes de borrar. No ampliar esto a auditoría general. Las consultas de jerarquía histórica deben permitir ver nodos eliminados que aún tengan métricas en el período.

La limpieza debe ser repetible y segura ante ejecuciones concurrentes; procesar lotes sin borrar registros activos. Registrar ejecución y fallos. Configuración propuesta del módulo: habilitación de captura, zona, retención, ventana de reintento, límites y limpieza. No registrar datos de prueba local en las métricas del entorno de destino.

## 6. Decisiones acordadas y detalles técnicos pendientes

Acuerdos actualizados el 2026-11-18. Las elecciones funcionales siguientes están cerradas. **T0 debe precisar los mecanismos técnicos antes de comenzar las tandas afectadas.** Esta revisión documental no acredita ejecución de T0.

| ID | Estado | Acuerdo | Detalle pendiente en T0 |
| --- | --- | --- | --- |
| D01 | Resuelta a nivel funcional | Cookie independiente y estado temporal en servidor; sin cookie fiable, no medir | Coordinación, actividad, renovación y caducidad |
| D02 | Resuelta a nivel funcional | Servicio backend registra el resultado real de cada búsqueda deliberada al resolverla | Identidad de acción, transporte, límites y aislamiento de fallos |
| D03 | Eliminada por cambio de alcance | Incluir personal autenticado en secciones públicas | Delimitar ajuste de credenciales inválidas en rutas públicas; no diseñar exclusión del personal |

### DECISIÓN ACORDADA — D01

**Descubrimiento:** compartir una sesión entre pestañas, cierre/reapertura e inactividad real requiere más que un UUID por render. Dos pestañas pueden iniciar simultáneamente; un cronómetro periódico no debe mantener viva una pestaña inactiva.

**Resolución:** cookie de métricas independiente y estado temporal en servidor, sin reutilizar cookies ni tablas de autenticación. La cookie identifica la sesión; no almacena el historial de navegación ni se vincula a una cuenta. Navegadores, perfiles y dispositivos distintos cuentan por separado.

**Reglas y consecuencias:** nueva sesión tras 30 minutos sin actividad real; login/logout no la reinician. Cerrar y reabrir antes del vencimiento conserva la sesión si la cookie sigue disponible. Sin cookie fiable, omitir métricas sin bloquear navegación; se acepta ese subregistro. En T0 fijar coordinación de primeras pestañas simultáneas, señales y frecuencia de actividad hacia servidor, atributos/duración de cookie, detección de indisponibilidad, expiración del estado temporal, margen para eventos tardíos y transición a nueva sesión. No fingir visitantes únicos ni aceptar dobles inicios como comportamiento normal.

### DECISIÓN ACORDADA — D02

**Descubrimiento:** Spring puede validar formato, pero un `resultCount` enviado por un navegador no demuestra que la búsqueda devolvió ese resultado. Consultar de nuevo puede producir otro resultado por cambios de catálogo. El buscador actual solo navega; el mismo término puede no volver a ejecutar la consulta.

**Resolución:** el flujo backend de búsqueda llama a un servicio nuevo de métricas con el término y resultado real de la misma consulta. Registrar cuando el servidor la resuelve correctamente, incluso si la respuesta se pierde. `PublicProductPageResponse` sigue siendo un DTO, no llama servicios. No exigir comprobante posterior del navegador, confiar en su `resultCount` ni reconsultar para verificar.

**Reglas y consecuencias:** cada envío deliberado tiene identidad propia; un reintento conserva esa identidad y no suma nuevamente. Dos envíos iguales son dos búsquedas. Recargas, paginación, filtros, historial y URL directa no son nuevos envíos. Un fallo de registro no debe revertir ni bloquear una búsqueda exitosa; se acepta subregistro. T0 precisará integración con `GET /api/public/products?q=...`, transporte y vigencia de identidad de acción, reintentos, aislamiento transaccional y límites de texto/cuerpo/frecuencia. No añadir escrituras indiscriminadas a todos los GET ni una segunda captura desde React. El texto se renderiza escapado; el endpoint público no es inmune a acciones falsificadas.

### DECISIÓN ELIMINADA — D03

**Antecedente de la decisión eliminada:** `AuthProvider` puede representar como anónimo un error de restauración y `publicService` deshabilita refresh automático. Ya no se necesita demostrar anonimato para contar, porque también se incluye navegación autenticada.

**Resolución:** incluir a empleados autenticados como `SUPER_ADMIN`, `ADMIN` y `USER` en las secciones públicas. No esperar autenticación ni mantener un estado especial de elegibilidad. Login/logout no interrumpen captura ni reinician la sesión de métricas. Administración y autenticación no generan métricas públicas; el panel conserva sus permisos.

**Consecuencia aceptada:** las cifras incluyen actividad del personal, que puede influir especialmente con poco tráfico. No representan exclusivamente compradores ni personas únicas.

**Ajuste de seguridad incluido:** el filtro JWT actual rechaza con 401 credenciales vencidas o inválidas incluso al consultar el catálogo público. En las rutas públicas seleccionadas, continuar como anónimo ante esas credenciales o sesiones revocadas, conservando controles privados y CSRF. No tratar fallos internos arbitrarios como credenciales inválidas ni borrar/renovar cookies desde analítica. T0 debe enumerar rutas y casos HTTP. Este problema es independiente de incluir empleados.

## 6.1 Contrato técnico cerrado por T0 — 2026-11-18

Esta sección concreta §5–§6 y prevalece sobre sus nombres y mecanismos tentativos, sin cambiar las reglas funcionales de §2. Todo componente mencionado aquí es **por implementar**. T0 solo produjo documentación. Se conserva arriba la propuesta original para trazabilidad.

### A. Decisiones técnicas y compatibilidad

- El responsable eligió navegadores modernos con Web Locks y almacenamiento compartido fiable; sin esas capacidades, omitir captura. No implementar un algoritmo alternativo de exclusión mutua con `localStorage`. La navegación continúa aunque falle cualquier capacidad de métricas.
- El responsable eligió reintento automático acotado de la búsqueda vigente, manteniendo identidad durante cinco minutos. Un nuevo envío cancela la entrega anterior y genera otra identidad, aunque el texto sea idéntico.
- Requerir contexto seguro (HTTPS en destino; localhost en desarrollo), generación criptográfica de UUID, Web Locks y lectura/escritura de `localStorage`. Verificar capacidades en ejecución; probar Chromium/Edge, Firefox y WebKit en T2/T5, sin prometer versiones no ensayadas. Frontend y API se publican bajo el mismo origen mediante proxy; no agregar captura cross-site.
- Usar cookie de sesión de métricas `GLG_METRICS`, aleatoria de 256 bits generada por servidor, `HttpOnly`, `SameSite=Lax`, `Path=/api/public`, sin `Domain`, `Secure` en destino. `Max-Age=2400` (40 minutos), renovado solo al aceptar actividad real. Los diez minutos adicionales cubren entrega tardía; la cookie no decide el corte de 30 minutos. Nunca usar cookies ni tablas de autenticación.
- Guardar hash SHA-256 del secreto en servidor. `sessionRef` es un UUID de referencia, no una credencial: requiere la cookie. En almacenamiento compartido conservar solo referencia, bootstrap en curso, última actividad y calibración temporal; no términos, entidades visitadas ni cola. Eliminar metadatos caducados al iniciar; los eventos pendientes viven únicamente en memoria.

### B. Creación, confirmación y coordinación de sesiones

Crear `MetricsSessionController` y `MetricsSessionService` en T1; `metricsSession.js` en T2. El bloqueo de Web Locks `glg-metrics-session` serializa resolución/renovación y lectura-modificación de metadatos entre pestañas del mismo origen. Ninguna ruta de navegación espera este bloqueo para renderizar. Si no se obtiene en 2 segundos, omitir esa captura; no crear una sesión alternativa.

1. Una entrada/navegación pública visible o interacción real solicita resolución. Si existe sesión confirmada compatible con la última actividad compartida, usarla. Antes de tomar decisiones releer el estado dentro del bloqueo. StrictMode comparte la misma promesa de inicialización.
2. Sin cookie confirmada, generar `bootstrapId` UUID bajo el bloqueo y persistirlo antes de enviar `POST /api/public/metrics/session`. El servidor crea una sesión **PENDING** y devuelve cookie más `{sessionRef, serverNow, status:"PENDING"}`. Todavía no suma inicio ni permite eventos.
3. Enviar `POST /api/public/metrics/session/confirm` con la referencia y la misma cookie, CSRF y tiempo original de actividad. Confirmar atómicamente estado, inicio horario y fecha inicial de captura. Repetir la confirmación devuelve la misma sesión sin incrementar. El inicio corresponde a la primera actividad que originó el bootstrap, no al momento del reintento.
4. Si confirmación no recibe cookie, responder `409 METRICS_COOKIE_UNAVAILABLE`, sin crear ni contar otra sesión. Desactivar captura en esa carga de página; una navegación completa posterior puede probar nuevamente. Las otras pestañas verifican cookie con el servidor, no confían solamente en metadatos locales.
5. Un bootstrap reintentado con el mismo UUID durante cinco minutos recupera la misma sesión pendiente y reemite la misma cookie. Para eso, conservar temporalmente el secreto de bootstrap cifrado con clave de configuración del servidor; no registrar ni guardar el secreto en claro. Borrar ese valor al confirmar o vencer. La clave se suministra por entorno, nunca al repositorio. Si falta la clave con captura habilitada, rechazar configuración al iniciar.
6. No emitir una nueva cookie desde eventos, búsqueda ni respuestas tardías de actividad. Solo resolución bajo el bloqueo puede rotarla o renovar su Max-Age. Con sesión activa, `resolve` acepta la actividad válida y devuelve ACTIVE sin requerir otra confirmación. Mientras haya actividad, hacer esta renovación como máximo una vez cada cinco minutos, impulsada por una señal real, no por un temporizador inactivo. Mantener el bloqueo hasta recibir respuesta; al agotarse un intento HTTP no iniciar otro bootstrap distinto. Una respuesta de una generación vieja no reemplaza metadatos nuevos. Si una pestaña muere, la siguiente reutiliza el bootstrap persistido; sin prueba de confirmación no cuenta.
7. Al vencer por inactividad, resolver una nueva sesión bajo el mismo bloqueo y confirmar antes de medir. Con cookie anterior válida, registrar vínculo temporal predecesora/sucesora, nunca vínculo de usuario. Conservarlo únicamente hasta vencer la entrega pendiente de la anterior. Así un evento previo puede usar su `sessionRef` original aunque el navegador ya envíe la cookie nueva. No aceptar una referencia ajena a esa cadena autorizada.

El cifrado temporal del bootstrap es una decisión de implementación de T0 para recuperar una respuesta perdida sin dobles inicios; no es identidad persistente del navegador. Usar AES-GCM con nonce nuevo por registro y clave de 256 bits. La clave es exclusiva del módulo; cambiarla invalida solo bootstraps pendientes, que se descartan sin contar. Las sesiones confirmadas usan únicamente el hash de cookie.

### C. Actividad, reloj y caducidades

- Actividad: navegación pública visible y eventos confiables del usuario (`pointerdown`, `keydown`, `scroll`, `touchstart`) con documento visible. Enfocar/mostrar una pestaña por sí solo no es actividad; tampoco temporizadores, respuestas HTTP, polling, efectos repetidos, movimientos de puntero ni reintentos. Registrar listeners pasivos donde corresponda y limpiar al salir del árbol público.
- Actualizar última actividad local bajo bloqueo con cada señal; coalescer comunicación al servidor a una solicitud por 15 segundos por origen. El envío pendiente lleva el instante de la última interacción, nunca el instante del temporizador. En `pagehide` intentar `fetch` con `keepalive` y CSRF si ya está disponible; no depender de su entrega ni obtener CSRF bloqueando el cierre.
- Antes de resolver caducidad enviar la última actividad local no confirmada si aún tiene menos de cinco minutos. No cerrar irrevocablemente una sesión durante el margen de entrega: una actividad tardía anterior al corte puede extenderla. Procesar tiempos en orden por sesión; una actividad anterior a la última aceptada no la reduce.
- Nueva sesión cuando `activityAt >= lastActivityAt + 30 minutos`; a 29:59.999 se conserva. Un evento técnico tardío nunca constituye nueva actividad ni crea sesión. Mantener referencias a la sesión original en cada elemento de la cola. Una sesión puede durar días si hay actividad continua.
- Instantes UTC en ISO-8601 con milisegundos; calendario de negocio en `America/Buenos_Aires`. El servidor devuelve `serverNow` para calibrar el reloj del navegador. Usar reloj monotónico dentro de la página para medir inactividad y detectar saltos del reloj de pared. Ante salto incompatible, resincronizar; descartar captura cuyo tiempo no pueda verificarse, sin inventar otra sesión.
- Admitir antigüedad de hasta 5 minutos y adelanto de hasta 30 segundos respecto del servidor; ajustar adelantos admitidos a `serverNow` antes de atribuir fecha. Una acción deja de reintentarse al alcanzar los cinco minutos. El servidor admite el límite exacto para solicitudes ya en tránsito; más antiguas son definitivas. El reloj en tests controla ambos extremos.
- Si falla la comunicación durante más de cinco minutos, se acepta pérdida; actividad no entregada a tiempo no se reconstruye. Al recuperar conectividad resolver el estado servidor y, si venció, crear una sesión nueva. No fusionar sesiones retroactivamente.
- Mantener estado de sesión y vistas hasta `lastActivityAt + 40 minutos`; eventos deduplicados hasta el máximo entre ese límite y `acceptedAt + 10 minutos`. Una sesión aún activa nunca se limpia por antigüedad desde su inicio. Pendientes de bootstrap: 5 minutos. Una cadena de renovación solo autoriza eventos originales aún dentro de su ventana, no navegación nueva atribuida a una sesión vieja.

### D. Contratos HTTP y firmas para T1/T2

Los POST usan JSON, credenciales y CSRF existentes, siempre `retryAuth:false`. Respuestas de sesión y búsqueda identificada llevan `Cache-Control: no-store`. No exponer secretos de cookie en cuerpos ni logs.

| Método y ruta | Entrada / salida |
| --- | --- |
| `POST /api/public/metrics/session` | `{bootstrapId, activityAt}`; resuelve cookie existente o crea pendiente; 200 con `{sessionRef,status,serverNow,lastActivityAt,expiresAt}`. Nunca incrementa por repetir bootstrap. |
| `POST /api/public/metrics/session/confirm` | `{sessionRef,activityAt}`; 200 con el mismo estado, ahora `ACTIVE`; incrementa inicio una vez. |
| `POST /api/public/metrics/activity` | `{sessionRef,activityAt}`; 204 al aceptar o ignorar actividad anterior. 409 `METRICS_SESSION_EXPIRED` si exige resolución. No crea sesiones. |
| `POST /api/public/metrics/events` | `{eventId,sessionRef,occurredAt,type,productId?,categoryId?,subcategoryId?}`; tipos `PRODUCT_VIEW` y `CATEGORY_VIEW`; 204 aceptado/duplicado/captura apagada. No admite inicio ni búsqueda como evento del cliente. |
| `GET /api/public/products` | Parámetros existentes sin cambios; cabeceras opcionales `X-Metrics-Search-Id`, `X-Metrics-Occurred-At`, `X-Metrics-Session`. Las tres forman metadatos de una acción deliberada. |

Validar UUID, IDs positivos y combinación exacta de campos por tipo. `CATEGORY_VIEW` acepta categoría sola o subcategoría con categoría opcional coherente; servidor determina todos los padres, hasta los dos niveles existentes. Producto inexistente/inactivo o destino inválido: 400, sin incrementos; una categoría válida sin productos sí cuenta. Una ficha requiere render exitoso y visible; no instrumentar consultas de carrito, relacionados ni tarjetas.

Errores de POST: 400 formato/entidad/tiempo inválido; 403 CSRF; 409 cookie/sesión incompatible o identidad reutilizada con otro payload; 413 cuerpo excesivo; 429 límite; 503 fallo transitorio de métricas. Códigos de dominio nuevos con prefijo `METRICS_`, dentro del contrato de errores existente. 204 por duplicado solo si coincide el fingerprint original. Captura apagada: sesión/confirmación devuelven 200 `{status:"DISABLED",serverNow}` sin cookie nueva; actividad/eventos 204 sin escrituras ni renovación. Frontend detiene envíos durante esa carga.

Firmas finales propuestas (tipos nuevos pertenecen al módulo `metrics`):

```text
MetricsSessionService.resolve(cookie, bootstrapId, activityAt, now) -> SessionResolution
MetricsSessionService.confirm(cookie, sessionRef, activityAt, now) -> SessionResolution
MetricsSessionService.touch(cookie, sessionRef, activityAt, now) -> void
MetricsIngestionService.accept(cookie, MetricsEventRequest, now) -> void
MetricsSearchService.recordSearch(SearchActionContext, originalTerm, totalElements) -> void
metricsSession.resolveSession(activityAt) -> Promise<SessionContext|null>
metricsSession.touchActivity(activityAt) -> void
MetricsProvider.trackProductView(productId) -> void
MetricsProvider.trackCategoryView(categoryId, subcategoryId) -> void
metricsService.sendEvent(event, {signal}) -> Promise<void>
getPublicProducts(params, {signal, searchAction}) -> Promise<PublicProductPageResponse>
```

El contexto de búsqueda contiene UUID, tiempo original, referencia y cookie validada; no rol, email ni ID de cuenta. La cookie se extrae en capa HTTP, no del JSON. Un `Clock` inyectable resuelve todos los instantes backend.

### E. Búsqueda deliberada, normalización y aislamiento

- `PublicLayout` crea acción UUID por submit no vacío. Un coordinador en el árbol público conserva la acción en memoria y la entrega al catálogo mediante contexto; el efecto del catálogo depende de URL **y** ID de acción. No poner identidad en URL, historial ni almacenamiento persistente. Consumirla una vez; recargar, volver, paginar o cambiar filtros no la recrea. StrictMode puede repetir transporte con el mismo ID, nunca generar otra acción.
- La búsqueda no espera inicialización de métricas: si no hay sesión confirmada al despachar, consultar sin cabeceras de métricas y aceptar subregistro. No reenviar una búsqueda exitosa solo para medirla. Las visitas pueden esperar en su cola hasta resolver sesión dentro de su ventana.
- Conservar `q` y parámetros originales en todos los reintentos de una acción. Resultado vacío se determina por `totalElements == 0`, no por tamaño de la página. Un error de catálogo no produce métricas. Sin las tres cabeceras válidas/cookie confirmada o con metadatos expirados, resolver catálogo normalmente y omitir captura; no devolver 400/429 por metadatos de analítica.
- Después de que `PublicProductService.list` complete su transacción de lectura y construya el DTO, el controller delega en una fachada de métricas. La escritura usa otro bean con `REQUIRES_NEW`; capturar el fallo fuera del proxy transaccional. No escribir dentro de la transacción `readOnly`, ni reconsultar catálogo, ni llamar servicios desde el DTO. El retorno HTTP ocurre después del intento de registro: una respuesta perdida tras commit conserva el conteo.
- Limitar adquisición de conexión de escritura a 250 ms y transacción/espera SQL de métricas a 1 segundo. Usar pool separado para escrituras de ingestión (máximo 2 conexiones), misma base MySQL, sin modificar el pool de catálogo. Esto acota degradación; no promete latencia cero. Historia del catálogo en T3 usa su transacción y pool existentes, no ese aislamiento.
- Un fallo de captura no se reintenta por separado si el catálogo devolvió éxito; se acepta subregistro. Si falla la entrega HTTP, reintentar la consulta original con el mismo ID. El primer registro exitoso fija término, fecha y condición de vacío; otro resultado posterior no reescribe ni vuelve a contar esa acción.
- Mantener validación actual de `q`: `strip()`, no vacío y hasta 160 unidades UTF-16. Normalización estadística: NFC, minúsculas con `Locale.ROOT`, colapsar espacios Unicode, quitar marcas diacríticas de letras excepto conservar `ñ`; almacenar clave NFC con comparación binaria `utf8mb4_bin`. `HORMIGÓN` y `hormigon` comparten clave; `año` y `ano` no. No cambiar búsqueda del catálogo. Limitar salida normalizada a 160 puntos de código; si excede, omitir métrica sin truncar/mezclar términos.
- Ampliar CORS solo con las tres cabeceras nuevas, manteniendo orígenes autorizados y credenciales actuales. No registrar términos ni cabeceras de métricas en logs. El filtro de logging inspeccionado usa URI sin query; verificar también proxy/servidor en T5.

### F. Límites y política de entrega

| Parámetro | Valor V1 y comportamiento |
| --- | --- |
| Ventana | 300 segundos desde la acción; reintentos a 1, 2, 4, 8, 16 y luego 30 segundos, con jitter positivo de hasta 20%; no programar fuera de ventana. |
| Reintentos permitidos | Fallo de red, timeout, 408, 429 y 5xx; `Retry-After` prevalece si es mayor. Otros 4xx definitivos. CSRF usa la única renovación/repetición existente del cliente. |
| Timeout cliente | 5 segundos por intento de analítica y 15 segundos por consulta de búsqueda; nunca superar el tiempo restante. Cancelación por navegación/acción nueva no se reintenta. |
| Cola de eventos | 100 elementos por pestaña, concurrencia 1; al llenarse descartar el nuevo. Una búsqueda vigente independiente de esa cola. No persistencia offline. |
| Cuerpo POST | 4 KiB, un evento por petición; 413 antes de parseo excesivo. Cabeceras de métricas: UUID de 36 caracteres y fecha ISO de hasta 30. |
| Ingestión | 120 eventos/búsquedas por minuto por sesión; actividad 8/minuto por sesión. Duplicados válidos se reconocen antes de descontar cuota de negocio. |
| Bootstrap | 20/minuto por origen de red para solicitudes sin sesión confirmada; renovaciones de sesión usan cuota de actividad. Limitador en memoria acotado a 10.000 claves con TTL de 2 minutos. Al saturar, rechazar nuevas claves con 429. No guardar IP en tablas ni logs de métricas. |

Usar ventanas de minuto UTC y contadores atómicos MySQL por sesión para límites compartidos entre instancias; limpiar cuotas tras dos minutos. Bootstrap usa IP de conexión, sin confiar en `X-Forwarded-For` no configurado; el límite es por instancia y puede afectar NAT compartido. Es una protección acotada, no defensa completa contra bots. `Retry-After` indica segundos hasta fin de ventana. En búsqueda, cuota agotada significa omitir registro, nunca rechazar resultados.

El bloqueo y reintentos de resolución tienen el mismo presupuesto de cinco minutos; al agotar espera de bloqueo no se inicia otra identidad. Un 409 de sesión en un evento viejo descarta ese evento: no reasignarlo a la nueva sesión. Solo una interacción nueva dispara resolución. Instrumentar contadores operativos de descartes/errores/duplicados sin contenido ni referencias personales.

### G. Persistencia y atomicidad

Usar SQL explícito en `MetricsRepository`, no una entidad JPA por tabla. Fechas `DATE`, instantes UTC `DATETIME(3)`, contadores `BIGINT` no negativos y UUID `CHAR(36)` ASCII binario. Un nodo se identifica con tipo `CATEGORY` o `SUBCATEGORY` más ID; nivel 0/1/2 es atributo de su ruta histórica. Nombres `VARCHAR(255)`, términos `VARCHAR(160)` con colación binaria. No FK hacia tablas de catálogo/autenticación.

| Tabla final | Clave y contenido mínimo |
| --- | --- |
| `metric_session` | PK `session_ref`; cookie hash único; estado, `started_at`, `last_activity_at`, `purge_after`, predecesora temporal. Índice `purge_after`. |
| `metric_bootstrap` | PK `bootstrap_id`; referencia, secreto cifrado/nonce y vencimiento; índice vencimiento. Se elimina al confirmar, sin borrar sesión. |
| `metric_event_receipt` | PK `(session_ref,event_id)`; tipo, hash de payload y `accepted_at`, `purge_after`. Incluye búsquedas; hash de búsqueda usa petición original, no resultado variable. |
| `metric_entity_seen` | PK `(session_ref,entity_type,entity_id)`; día y ruta de primera visita. Se conserva mientras la sesión esté activa. |
| `metric_search_daily` | PK `(business_date,normalized_term)`; `search_count`, `empty_count`. |
| `metric_product_daily` | PK `(business_date,product_id)`; `session_count`. Índice `(product_id,business_date)`. |
| `metric_category_daily` | PK `(business_date,node_type,node_id,category_id,parent_subcategory_id,level)`; `session_count`. IDs ausentes representados por 0, nunca NULL en clave. Índice `(category_id,parent_subcategory_id,business_date)`. |
| `metric_session_hourly` | PK `(business_date,hour)`; `session_count`; hora 0–23. |
| `metric_catalog_dimension` | PK `(entity_type,entity_id)`; último nombre, marca de baja. Sin historial general. |
| `metric_capture_state` | PK singleton 1; `first_capture_at` inicialmente NULL, `enabled` inicialmente false. |
| `metric_rate_window` | PK `(session_ref,minute_start,bucket)`; cantidad, vencimiento; buckets `EVENT` y `ACTIVITY`. |

En ingestión, bloquear la fila de sesión y confirmar en una única transacción recibo de evento, marcas nuevas de entidades, dimensiones y aumentos. Bloquear nodos en orden estable tipo/ID; si padre e hijo ya vistos no incrementar. Deduplicar entidad por ID, no por ruta: una reubicación dentro de la sesión no crea otra vista. Conservar ruta de cada primera visita; las sesiones nuevas reflejan la jerarquía nueva. Un rollback deja cero cambios parciales. Dos requests simultáneos deben producir un único recibo/contador.

Para producto/categoría, fingerprint incluye tipo, referencia, instante original e IDs. Para búsqueda incluye esos metadatos y todos los parámetros originales del catálogo en orden canónico, preservando texto original; el resultado no integra el fingerprint. Reutilizar ID con otro payload se rechaza (POST 409; GET omite captura). No conservar texto original en recibos, solo hash.

Confirmación incrementa inicio horario e inicializa `first_capture_at` con el menor inicio confirmado, sin reiniciarlo al reiniciar/habilitar aplicación. Captura efectiva exige propiedad `metrics.enabled=true` y estado persistente `enabled=true`; ambas falsas inicialmente. Desactivar no borra historia ni renueva sesiones. Habilitación requiere procedimiento explícito en T5, no se agrega endpoint administrativo en V1.

T1 crea esquema usando la próxima versión Flyway libre (hoy V1–V14 existen). T3 implementa limpieza cada 10 minutos de temporales y diariamente a las 03:15 de Buenos Aires de agregados; lotes de 500, índices de expiración/fecha y bloqueo transaccional de cada lote. Revalidar caducidad bajo bloqueo de sesión para no borrar una sesión recién renovada. Borrar hijos temporales antes de sesión. Dos workers deben ser seguros mediante `FOR UPDATE SKIP LOCKED`; reintentos de limpieza no cambian contadores.

Retención: límite de calendario de §2.6; no ofrecer días borrados como observados. Dimensiones borradas del catálogo se eliminan de métricas solo cuando ya no hay agregados ni marcas temporales que las referencien. Mantener dimensiones activas. Nombres se sincronizan en transacción del catálogo en T3; un fallo impide esa mutación para no perder historia, a diferencia de la captura pública tolerante a fallos. Mantener captura de destino apagada hasta completar T3–T5.

### H. Reporte y seguridad delimitada

`GET /api/admin/metrics/summary` acepta `from`/`to` juntos o ninguno (30 días), `categoryId` y `subcategoryId` opcionales; este último requiere categoría y representa el padre de nivel 1 para explorar nivel 2. Validar pertenencia contra rutas históricas conservadas del período, incluso nodos borrados, no solamente contra catálogo actual. Aplicar filtros jerárquicos solo a rankings de categorías/subcategorías; búsquedas, productos y sesiones conservan el período global.

Respuesta final propuesta: `{zone,captureStartedAt,retainedFrom,requestedRange:{from,to},effectiveRange:{from,to}|null,totals:{sessions,searches,emptySearches},hours:[{hour,count}],weekdays:[{isoDay,count}],searches:[{term,count}],emptySearches:[{term,count}],products:[{id,name,deleted,count}],categories:[{id,name,deleted,count}],subcategories:[{id,parentId,level,name,deleted,count}]}`. Listas top 20 independientes; `hours` tiene 24 elementos y `weekdays` 7 (1=lunes). Ranking vacío `count` significa búsquedas vacías. Empate por término binario o ID ascendente. Sin captura: cobertura nula y datos vacíos/ceros, claramente distinguibles de cobertura observada. Rango totalmente anterior a cobertura: `effectiveRange:null`; parcialmente anterior: intersección explícita. Rango invertido, futuro o filtro inválido: 400. No calcular totales sumando top 20.

Permitir continuar anónimo ante credencial vencida, inválida, identidad inexistente/deshabilitada/incompatible o sesión revocada/expirada **solo** en:

- `GET /api/public/products`, `/api/public/products/{id}`, `/api/public/products/{id}/related`, `/api/public/catalog`, `/api/public/offers`.
- `POST /api/public/metrics/session`, `/session/confirm`, `/activity`, `/events` (las tres últimas bajo el mismo prefijo `/api/public/metrics`).

Usar coincidencia de método y plantilla exacta, no `startsWith("/api/public")`. No incluir suscripciones, `/api/auth/me`, administración ni mutaciones del catálogo. Credencial válida conserva principal/rol; ausencia de cookie sigue anónima. El ajuste no escribe ni borra cookies de autenticación y no dispara refresh/logout. `OPTIONS` conserva el manejo CORS previo sin captura.

El código actual usa `IllegalArgumentException` para varias credenciales inválidas. T1 debe introducir rechazo tipado de credencial para esas ramas conocidas (incluidos validadores de JWT/sesión), manteniendo códigos 401 privados; **no** convertir cualquier `IllegalArgumentException`, excepción de infraestructura o `AuthenticationServiceException` en anonimato. Capturar únicamente expiración, parseo/firma y rechazos de identidad/sesión identificados. Fallo de base de usuarios u otro error interno mantiene error, nunca sigue cadena como anónimo. Preservar tests privados existentes y agregar casos públicos.

POST de métricas sin CSRF válido: 403, incluso anónimo/con JWT vencido. Reporte: anónimo o credencial inválida 401, USER 403, ADMIN/SUPER_ADMIN 200. `/api/public/**` desconocido permanece denegado. El contrato no reduce permisos privados.

### I. Escenarios de aceptación definidos (por ejecutar)

Reloj controlable, zona Buenos Aires, DB aislada; P1/P2 activos, categoría C=10, S1=20 hija de C, S2=30 hija de S1. Cada caso parte de contadores cero salvo indicación. En cada caso verificar HTTP y tablas; en T2/T5 también UI y cookie real.

| ID / tanda | Entradas y secuencia | Resultado esperado |
| --- | --- | --- |
| A01 / T1,T2,T5 | Dos pestañas sin cookie navegan a las 10:00 simultáneamente, bootstrap/confirm concurrentes y StrictMode. | Una sesión ACTIVE, un inicio a las 10, una cookie compartida. Confirmación repetida no suma. |
| A02 / T1,T2 | Perder respuesta de bootstrap; segunda pestaña recupera mismo bootstrapId; perder respuesta de confirmación y repetir. | Misma referencia y cookie; un solo inicio, sin pendientes persistentes tras confirmación. |
| A03 / T1,T2,T5 | A envía `CEMENTO` ID X y `cemento` ID Y, ambos totalElements=2; repetir X con respuesta perdida. | Término `cemento`: 2 búsquedas y 0 vacías. Dos submits disparan consulta aunque URL coincida. |
| A04 / T1,T2 | Z busca `inexistente`, totalElements=0; reintentar Z cuando ahora totalElements=1. | Una búsqueda y una vacía, resultado del primer commit. GET directo/paginación/recarga/historial posteriores no incrementan. |
| A05 / T1,T3 | A abre P1 a 2026-11-18 23:59 y repite 2026-11-19 00:01; abre P2 a 00:02. | Un inicio el 18; P1=1 el 18 y 0 el 19; P2=1 el 19. |
| A06 / T1,T2 | A visita S2, S1 y C, recarga y pagina. | C=1, S1=1, S2=1. Si C ya estaba visto, visitar S2 solo aumenta S1/S2. C válido sin productos también cuenta. |
| A07 / T1,T2 | Última actividad 10:00; acción 10:29:59.999. Caso independiente: acción 10:30:00.000. | Primer caso misma sesión; segundo nueva sesión e inicio adicional. Repetir P1 suma solo en la nueva. |
| A08 / T1,T2 | Actividad real 10:29:55 entregada 10:30:05, antes de resolver; luego acción 10:30:10. | No dividir sesión: última actividad 10:29:55 impide vencimiento. Un reintento con instante 10:00 no la prolonga. |
| A09 / T1,T2,T5 | Bloquear cookie; bootstrap responde pero confirmación llega sin cookie. | 409, cero inicios/eventos, navegación/búsqueda/WhatsApp disponibles; no bucle de sesiones nuevas. |
| A10 / T2,T5 | Web Locks o almacenamiento no disponible; luego navegar/buscar. | Cero métricas, sin error visible de analítica ni bloqueo de catálogo. |
| A11 / T1,T2,T5 | Empleado USER/ADMIN/SUPER_ADMIN visita P1; logout/login y repite antes de 30 min. | Una sesión y P1=1 para cada contexto independiente; autenticación no modifica identidad de métricas. |
| A12 / T1,T5 | Cada ruta pública enumerada con JWT expirado, mal firmado y sesión revocada; POST con/sin CSRF. | GET funcional y POST válido permitido como anónimo; POST sin CSRF 403. Fallo interno simulado no se convierte en anónimo. |
| A13 / T1,T3 | Mismas credenciales contra `/api/auth/me` y reporte; USER válido al reporte; ADMIN/SUPER_ADMIN válidos. | 401 privados inválidos; USER 403 al reporte; administradores 200. Suscripciones conserva contrato previo. |
| A14 / T1,T5 | Evento E confirma incremento, se pierde respuesta, repetir E concurrentemente. Cambiar payload conservando E. | Un incremento; duplicado 204, cambio 409. Error SQL entre marca y aumento deja ambas operaciones sin efecto. |
| A15 / T1,T2 | Evento de sesión anterior en tránsito al rotar cookie; original tiene <5 min. Repetir al superar 5 min. | Atribución original una vez con vínculo autorizado; vencido se descarta, no suma en sesión nueva. |
| A16 / T1,T2 | Caída de escritura de métricas al resolver catálogo; 429/503/red al enviar eventos; nuevo submit durante reintento. | Catálogo exitoso llega sin métrica; cola reintenta con misma identidad dentro de 300 s; nuevo submit cancela anterior. No refresh/logout. |
| A17 / T1,T3 | Sesión activa por 2 días; ejecutar limpieza concurrente. Otra inactiva supera lastActivity+40 min. | Activa y sus vistas sobreviven; inactiva se limpia sin tocar agregados; no reaparece duplicación por limpiar marcas activas. |
| A18 / T1,T3 | `HORMIGÓN`, `hormigon`, `año`, `ano`; límites de 160 y 161 unidades UTF-16. | Primer par agrupa, segundo no; 160 cumple catálogo, 161 conserva su 400 previo; no truncamiento estadístico. |

Los escenarios originales de T3–T5 siguen vigentes: períodos, cobertura, historial de nombres, limpieza de 12 meses, panel, permisos y regresión de carrito/WhatsApp. Esta tabla añade entradas concretas para T0; no sustituye ni acredita esas pruebas.

### J. Asignación a tandas y resultado técnico

T1 incorpora sesiones/bootstrap/confirmación, ingestión, límites, esquema, servicio de búsquedas y ajuste JWT/CORS con sus tests. T2 incorpora coordinación, actividad, identidad por submit y entrega React. T3 conserva reportes/historia/limpieza; T4 panel; T5 validación integral y operación. Agregar estos componentes a los mapas de cada tanda al ejecutarla, sin interpretar su ausencia en el mapa inicial como exclusión.

No hay decisiones bloqueantes pendientes al cierre documental de T0. Los valores técnicos aquí fijados son decisiones de T0, no capacidades existentes. Si la implementación demuestra incompatibilidad, registrar incidente y detener la parte afectada antes de cambiar este contrato. Viabilidad ejecutada, rendimiento y compatibilidad real quedan **NO PROBADOS**.

## 7. Orden de implementación

| Tanda | Objetivo | Depende de | Estado |
| --- | --- | --- | --- |
| T0 | Cerrar diseño técnico y ejemplos de aceptación | Acuerdos de §6 | COMPLETA (documental) |
| T1 | Persistencia, ingestión y deduplicación | T0 | COMPLETA (backend local; captura apagada) |
| T2 | Sesiones públicas e instrumentación React | T1 | Planificada |
| T3 | Reportes, historia de dimensiones y limpieza | T1, contrato cerrado de T0 | COMPLETA (backend local) |
| T4 | Panel administrativo | T2, T3 | COMPLETA (frontend local) |
| T5 | Validación integral y preparación operativa | T4 | Planificada |

```text
T0 → T1 ──→ T2 ──┐
        └─→ T3 ──┴→ T4 → T5
```

T3 puede construirse con datos controlados sin esperar tráfico de React. La captura del entorno de destino permanecerá deshabilitada hasta completar historia de dimensiones, limpieza y validación; no habilitar parcialmente una función que pierda información histórica.

## Tanda T0 — Diseño técnico verificable

**Objetivo:** convertir los acuerdos de §6 en contratos técnicos concretos y criterios verificables, conservando las reglas acordadas.

**Depende de:** acuerdos de §6 y sus detalles técnicos pendientes.

### Mapa de código

Sin modificaciones productivas. Revisar las rutas citadas en §3, cliente HTTP, seguridad y pruebas existentes. Actualizar este documento con las resoluciones, firmas finales propuestas, tablas, límites, política temporal y compatibilidad.

### Clases/archivos nuevos

Ninguna clase productiva. No crear migraciones ni tests en esta tanda documental.

### Flujo de la tanda

Inspección → resolución explícita → contrato de ejemplos → actualización del plan. No se incluye diagrama secuencial de código porque la tanda es documental.

### Tests necesarios

Definir ejemplos ejecutables para las tandas siguientes: dos pestañas simultáneas, dos envíos idénticos del buscador, medianoche, hijo y padre ya visitado, expiración exacta a 30 minutos, respuesta perdida, cookie de métricas bloqueada y empleado autenticado o con credencial vencida. Incluir continuidad de sesión en login/logout y preservación de permisos privados. Precisar entradas y resultados esperados, no solo nombres de tests.

### Qué NO queda probado

**NO PROBADO:** viabilidad ejecutada ni rendimiento de la solución.

**RIESGO:** un contrato consistente puede fallar al integrarse.

**TRATAMIENTO:** cubrir en T1–T5; no habilitar captura como resultado de T0.

### Commit sugerido

`docs: cerrar contrato tecnico de metricas v1` — solo este plan y decisiones vinculadas. No ejecutar durante la preparación actual.

### Criterio de cierre

- [x] Mecanismos de D01/D02 y ajuste público de seguridad especificados conforme a §6; D03 eliminada del diseño de captura.
- [x] Contratos, caducidades, límites y escenarios concretos sin ambigüedad bloqueante.
- [x] Acuerdos funcionales preservados; mapa de tandas actualizado.

### Resultado de ejecución

**Estado: COMPLETA (documental), 2026-11-18.**

- **Cambios realizados:** contrato §6.1, decisiones D01/D02 concretadas, seguridad delimitada y 18 escenarios de aceptación; informe [resultado-tanda-0.md](resultado-tanda-0.md).
- **Diferencias respecto del plan:** ninguna de alcance; se incorporan contratos de bootstrap/confirmación, pool acotado de ingestión y recuperación temporal de cookie como mecanismos de las decisiones previstas en T0.
- **Tests ejecutados / exitosos / fallidos:** no se implementaron ni ejecutaron tests funcionales, conforme al alcance documental. Revisión de consistencia y archivos registrada en el informe; no equivale a PASS de implementación.
- **Incidentes:** ninguno de ejecución funcional; hallazgos de integración documentados en el informe y resueltos a nivel de contrato.
- **Tests faltantes:** viabilidad, MySQL, navegador, seguridad y regresión por ejecutar en T1–T5.
- **Riesgos residuales:** subregistro, compatibilidad por verificar, sincronización temporal, coste de SQL y abuso público; sin validación de destino.
- **Decisiones pendientes descubiertas:** ninguna bloqueante; cambios necesarios durante implementación requieren detener la parte afectada.
- **Archivos modificados:** este plan y el informe nuevo. No se modificó código productivo, configuración ni migraciones. T1–T5 no iniciadas.

## Tanda T1 — Persistencia e ingestión atómica

**Objetivo:** recibir eventos válidos, incluir navegación pública del personal y registrar una sola vez cada evento/entidad por sesión.

**Depende de:** T0 y acuerdos de §6.

### Mapa de código

```text
[MODIFICADO] JAVA/security/config/SecurityConfig.java
└─ filterChain(...): permisos acotados y CSRF preservado
[MODIFICADO] JAVA/security/jwt/JwtRequestFilter.java
└─ credenciales inválidas: continuar como anónimo solo en rutas públicas seleccionadas
    ↓
[NUEVO] JAVA/metrics/controller/MetricsEventController.java
└─ ingest(...) [PROPUESTO]: entrada pública validada
    ↓
[NUEVO] JAVA/metrics/service/MetricsIngestionService.java
└─ ingest(...) [PROPUESTO]: identidad, tiempo, catálogo y reglas
    ↓
[NUEVO] JAVA/metrics/repository/MetricsRepository.java
└─ recordOnceAndIncrement(...) [PROPUESTO]: unicidad + incrementos
    ↓
[NUEVO] BE/src/main/resources/db/migration/V{next}__create_metrics.sql
└─ MySQL: agregados, dimensiones y estado temporal

[MODIFICADO] JAVA/catalog/product/controller/PublicProductController.java
└─ list(...): recibir identidad de envío deliberado según contrato de T0
    ↓ consulta existente a PublicProductService.list(...)
[NUEVO] JAVA/metrics/service/MetricsSearchService.java
└─ recordSearch(...) [PROPUESTO]: término y resultado real de la consulta
    ↓ MetricsRepository: deduplicación y agregado atómicos
    fallo de registro aislado de la respuesta del catálogo; DTO sin lógica de ejecución
```

### Clases/archivos nuevos

Además del mapa: `JAVA/metrics/dto/MetricsEventRequest.java` (contrato de entrada, usado por controller), `JAVA/metrics/service/SearchTermNormalizer.java` (`normalize(...)`, usado por ingestión), `JAVA/metrics/config/MetricsProperties.java` (validación de límites y zona). Todos propuestos. Las clases de estado de sesión se precisan en T0 conforme a D01; no crear una entidad por tabla de forma automática si el repositorio SQL no la necesita.

### Flujo de la tanda

```mermaid
sequenceDiagram
    participant C as MetricsEventController (propuesto)
    participant S as MetricsIngestionService (propuesto)
    participant R as MetricsRepository (propuesto)
    participant DB as MySQL
    C->>S: ingest(request, metricsSession)
    S->>S: Validar sesión de métricas, tipo, tiempo y dimensiones
    S->>R: recordOnceAndIncrement(validatedEvent)
    R->>DB: Iniciar transacción y reclamar identidad única
    alt Duplicado
        DB-->>R: Ya registrado, no sumar
    else Nuevo evento
        R->>DB: Reclamar entidades no vistas y aumentar agregados
    end
    R->>DB: Commit
    DB-->>C: Confirmación sin datos del visitante
```

### Cambios de persistencia/configuración

Crear tablas de §5 tras cerrar los contratos técnicos de T0; inyectar reloj para pruebas; fecha de negocio explícita. Captura deshabilitada por defecto hasta T5. Mantener el formato de errores del proyecto. No debilitar globalmente CSRF para facilitar la recepción pública.

### Tests necesarios

- **Unitarios:** `normalizesAccentsButPreservesEnye`, entradas vacías y límites; demuestra agrupación acordada sin cambiar la búsqueda del catálogo.
- **HTTP/seguridad:** evento anónimo válido, cuerpo/tipo/ID inválidos, CSRF faltante, usuario autenticado incluido y error transitorio. Credenciales vencidas, inválidas y sesiones revocadas permiten las rutas públicas seleccionadas; las privadas siguen rechazando acceso y los errores internos no se convierten en anonimato. Demuestra que el cliente no decide permisos ni jerarquía.
- **Integración MySQL:** migración desde esquema previo y base vacía; índices y contadores; rollback si falla un incremento. Demuestra que no se confirma la marca de evento sin los datos ni viceversa.
- **Concurrencia MySQL:** 100 acciones de búsqueda distintas registradas por el servicio backend → 100 búsquedas; 100 intentos de la misma acción → 1; dos eventos diferentes del mismo producto/sesión → 1; hijos concurrentes → padre una sola vez.
- **Temporales:** sesión que cruza medianoche, eventos fuera de ventana y reintento posterior al commit. Demuestra atribución original y ausencia de duplicados.
- **Búsqueda en backend:** resolución exitosa cuenta incluso con respuesta perdida; consulta fallida no cuenta; fallo del servicio de métricas no impide devolver resultados. Reintentos conservan identidad y no duplican; consultas sin envío deliberado no registran búsquedas. No aceptar cantidades declaradas por el navegador como fuente del resultado.

### Qué NO queda probado

**NO PROBADO:** navegador, coordinación real de pestañas, bloqueo por extensiones, carga masiva.

**RIESGO:** API correcta pero frontend genera sesiones o acciones incorrectas; abuso superior a límites básicos.

**TRATAMIENTO:** navegador en T2/T5; carga masiva y anti-bot exhaustivo fuera de V1, documentados como riesgo residual.

### Commit sugerido

`metricas: agregar captura y agregados atomicos` — módulo backend, migración y pruebas asociadas juntos.

### Criterio de cierre

- [x] Migraciones y casos de concurrencia ejecutados con MySQL real, sin omisión por falta de Docker.
- [x] Permisos, CSRF y deduplicación comprobados.
- [x] Regresión relevante del catálogo y autenticación aprobada o incidentes visibles.
- [x] Captura aún no habilitada en destino; faltantes y decisiones registrados.

### Resultado de ejecución

**Estado: COMPLETA, 2026-11-18 — validación local de backend, captura deshabilitada.**

**Cambios realizados:** módulo `metrics`, V15 con once tablas, cookie/confirmación y bootstrap cifrado, ingestión SQL atómica, cuotas, captura aislada de búsquedas, endpoints con CSRF y ajuste acotado de JWT/CORS. Sin implementar T2 ni tandas posteriores.

**Diferencias respecto del plan:** `REQUIRES_NEW` mediante `TransactionTemplate` en otro bean y pool privado, con `READ_COMMITTED` para observar al escritor precedente después del bloqueo. Mismo contrato funcional y arquitectura acordada.

**Tests ejecutados y exitosos:** `mvnw.cmd test`: 701 tests, 0 fallos/errores/omitidos. Empaquetado final con `-Dtest=Metrics*Test,JwtRequestFilterTest,PublicProductHttpTest`: 59 tests, 0 fallos/errores/omitidos y JAR generado. Incluye MySQL 8.4 real para migración, rollback y concurrencia. No sumar ambas cifras como tests únicos.

**Tests fallidos e incidentes:** primer intento con incompatibilidad de identificador H2, visibilidad de cuota bajo REPEATABLE_READ y permiso del trigger de fallo del test; corregidos y revalidados. La suite completa finalizó funcionalmente con éxito, pero Surefire forzó el cierre de su JVM tras 30 segundos; causa no confirmada, pendiente investigar el cierre de recursos. El empaquetado específico posterior terminó normalmente.

**Tests faltantes y riesgos residuales:** ninguna prueba obligatoria T1 pendiente. Navegador/pestañas/transporte real, alta carga y entorno de destino no validados. Limpieza e historia en mutaciones siguen pendientes de T3; mantener captura apagada. Los límites no eliminan abuso ni subregistro.

**Decisiones pendientes descubiertas:** ninguna funcional o arquitectónica. No se habilitó producción.

**Archivos modificados:** módulo backend de métricas, V15, controlador público, seguridad/JWT/validador, enum de errores, pruebas nuevas y de JWT, este plan e [informe detallado de T1](resultado-tanda-1.md), con incidentes y checklist.

## Tanda T2 — Sesiones e interacciones en React

**Objetivo:** generar exclusivamente las acciones acordadas sin bloquear los recorridos públicos.

**Depende de:** T1 y contratos técnicos de T0 conforme a §6.

### Mapa de código

```text
[MODIFICADO] FE/src/public/PublicLayout.jsx
└─ search(event): identidad por envío deliberado, incluso con término repetido
[MODIFICADO] FE/src/public/CatalogPage.jsx
└─ carga de catálogo: enviar identidad de búsqueda; registrar destino de categoría tras carga exitosa
[MODIFICADO] FE/src/public/ProductDetailPage.jsx
└─ efecto de ficha válida: trackProductView(...) [PROPUESTO]
    ↓
[NUEVO] FE/src/metrics/MetricsProvider.jsx
└─ trackProductView / trackCategoryView [PROPUESTOS]
    ├─ FE/src/metrics/metricsSession.js
    │  └─ resolveSession / touchActivity [PROPUESTOS]
    └─ FE/src/metrics/metricsService.js
       └─ sendEvent(...) [PROPUESTO]
           ↓ FE/src/services/apiClient.js: apiRequest(...) [EXISTENTE]
           ↓ POST de métricas
```

Modificar `FE/src/services/endpoints.js` para las rutas y `publicService.js` para transportar la identidad de búsqueda según T0. No agregar a `AuthProvider.jsx` lógica de exclusión de empleados ni espera de autenticación para medir. No colocar métricas dentro de `getPublicProduct(...)`, que usa también el carrito.

### Clases/archivos nuevos

Los tres módulos del mapa son propuestos. `FE/src/metrics/metricsQueue.js`, `enqueue(...)` y `flush(...)` propuestos: cola acotada en memoria y reintentos; lo usa `metricsService`. Agregar tests junto a estos módulos y ampliar `PublicPages.test.jsx`.

### Flujo de la tanda

```mermaid
sequenceDiagram
    actor V as Visitante
    participant L as PublicLayout
    participant P as CatalogPage
    participant B as Backend
    participant S as MetricsSearchService (propuesto)
    V->>L: search(event)
    L->>P: Término y nueva identidad de envío
    P->>B: getPublicProducts(..., identidad de envío), cookie de métricas
    B->>B: Resolver consulta del catálogo
    B->>S: recordSearch(sesión, acción, término, resultado real)
    S->>S: Deduplicar y registrar; aislar fallos de captura
    B-->>P: Respuesta exitosa, con o sin productos
    Note over B,S: Si la respuesta se pierde después del registro, la búsqueda ya cuenta
    Note over P,B: Reintentar conserva la identidad; otro submit genera una nueva
    Note over V,P: Un fallo de captura no impide devolver resultados; React no envía otra métrica de búsqueda
```

### Cambios de persistencia/configuración

Cookie compartida de métricas y estado temporal en servidor según D01; comunicación de actividad y coordinación definidas en T0. No guardar pendientes de red permanentemente. No usar tokens de autenticación como identificadores de métricas ni introducir datos de sesión en el carrito.

### Tests necesarios

- **Frontend:** StrictMode y rerenders no duplican; ficha exitosa sí, error no; cambiar variante no suma. Refresco de carrito y relacionados no generan vistas.
- **Búsquedas:** dos submits iguales → dos; URL directa, back, reload y paginación → cero nuevos envíos; respuesta vacía → total +1 y sin resultados +1; respuesta obsoleta/cancelada no se atribuye a otra acción; si el servidor ya resolvió la consulta, su búsqueda cuenta aunque el navegador no reciba o muestre esa respuesta.
- **Categorías:** hijo → padres; dos hijos → padre único; filtro inválido/error no cuenta; destino válido vacío sí.
- **Sesión:** antes del corte conserva ID, en el corte renueva; interacción real prolonga, temporizador solo no. Recargar y reabrir conserva según contrato.
- **Navegador acotado:** dos pestañas concurrentes, visibilidad y cookie; cookie bloqueada omite captura sin impedir navegación; demuestra coordinación real que jsdom no acredita.
- **Fallos y autenticación:** cola agota ventana; cerrar pierde pendientes; login/logout conservan captura y sesión de métricas; no esperar la restauración de autenticación. Personal autenticado cuenta en público; administración/autenticación no. La navegación funciona con API de métricas caída.

### Qué NO queda probado

**NO PROBADO:** números del panel completo, todos los navegadores, persistencia offline.

**RIESGO:** compatibilidad limitada y subregistro por cierres/fallos; discrepancias de presentación.

**TRATAMIENTO:** panel T4 e integral T5; pérdida acotada aceptada por contrato. Compatibilidad mínima precisada en T0; sin cookie fiable se omite captura según D01.

### Commit sugerido

`metricas: registrar sesiones y navegacion publica` — instrumentación, coordinación, cola y pruebas relacionadas.

### Criterio de cierre

- [ ] Casos de sesión, acciones repetidas y StrictMode aprobados.
- [ ] Dos pestañas comprobadas en navegador real.
- [ ] Búsqueda, carrito y WhatsApp conservan comportamiento previo.
- [ ] `npm test`, `npm run lint` y `npm run build` ejecutados con resultados registrados.
- [ ] Incidentes, faltantes y riesgos residuales documentados.

### Resultado de ejecución

**Estado** COMPLETA · 2026-11-18. Validación local de T2.

**Cambios realizados** React coordina sesiones públicas y actividad con Web Locks y cookie confirmada. Registra vistas válidas de ficha y catálogo con reintentos en memoria y envía búsquedas deliberadas con identidad estable a los endpoints de T1.

**Diferencias respecto del plan** La validación del destino se apoya en el catálogo público porque una lista vacía también puede corresponder a un filtro inexistente. El error HTTP existente aporta el reloj para futuras acciones si el primer instante resulta inválido.

**Tests ejecutados y exitosos** 402 pruebas de React en 43 archivos con `npm test -- --maxWorkers=2`. Lint y build exitosos. `MetricsBrowserIT` pasó en Edge, Firefox y WebKit con MySQL 8.4 aislado. Se verificaron dos pestañas, recuperación poscommit, agregados, continuidad al autenticar y regresión de búsqueda, carrito y WhatsApp.

**Tests fallidos e incidentes** La corrida concurrente con workers predeterminados agotó tiempo en pruebas administrativas que pasaron con dos workers. Se corrigió una consulta extra al repetir el mismo término y se ajustó el ejecutor de navegador para observar los reintentos y las cabeceras.

**Tests faltantes y riesgos residuales** La visibilidad se probó con una transición controlada. El comportamiento con suspensión del sistema, HTTPS y proxy de destino quedan para T5. Los cierres y la conectividad intermitente pueden causar subregistro.

**Decisiones pendientes descubiertas** Ninguna. Durante T2 la captura se habilitó únicamente en las bases de prueba.

**Archivos modificados** Módulo React de métricas, páginas públicas, cliente HTTP, pruebas React, ejecutor de navegador con Spring y MySQL, y documentación de T2. El [informe de ejecución de T2](resultado-tanda-2.md) incluye los incidentes y el checklist de cierre.

## Tanda T3 — Reportes, dimensiones históricas y conservación

**Objetivo:** producir estadísticas correctas por período y mantener su integridad al cambiar el catálogo o limpiar datos.

**Depende de:** T1 y contrato de T0.

### Mapa de código

```text
[NUEVO] JAVA/metrics/controller/MetricsReportController.java
└─ summary(...) [PROPUESTO]: autorización y filtros
    ↓
[NUEVO] JAVA/metrics/service/MetricsReportService.java
└─ summary(...) [PROPUESTO]: rango y cobertura
    ↓
[MODIFICADO, creado en T1] JAVA/metrics/repository/MetricsRepository.java
└─ querySummary(...) [PROPUESTO]: agregación y top 20

[MODIFICADO] JAVA/catalog/product/service/ProductServiceImpl.java
└─ update(id, request) [EXISTENTE]: sincronizar nombre estadístico
[MODIFICADO] JAVA/catalog/category/service/CategoryServiceImpl.java
└─ update(id, request), delete(id) [EXISTENTES]: nombre y baja
[MODIFICADO] JAVA/catalog/subcategory/service/SubcategoryServiceImpl.java
└─ update(id, request), delete(id) [EXISTENTES]: nombre y baja
    ↓
[NUEVO] JAVA/metrics/service/MetricsDimensionService.java
└─ syncName(...), snapshotBeforeDelete(...) [PROPUESTOS]
   actualizar nombre tras cambio; conservar último nombre antes del borrado

[NUEVO] JAVA/metrics/service/MetricsRetentionJob.java
└─ purgeExpired(...) [PROPUESTO] → repositorio → MySQL
```

Los métodos de mutación indicados existen en la inspección. Integrar las llamadas propuestas dentro de su transacción, después de validar permisos y reglas de negocio; no añadir llamadas a todas las operaciones indiscriminadamente. ProductServiceImpl no expone borrado físico en la inspección: no agregarlo para implementar estadísticas.

### Clases/archivos nuevos

Además del mapa: `JAVA/metrics/dto/MetricsSummaryResponse.java`, reporte propuesto usado por controller; `JAVA/metrics/service/MetricsPeriodResolver.java`, `resolve(...)` propuesto para fechas y cobertura. No crear un historial general de cambios de catálogo.

### Flujo de la tanda

```mermaid
sequenceDiagram
    actor A as Administrador
    participant C as MetricsReportController (propuesto)
    participant S as MetricsReportService (propuesto)
    participant P as MetricsPeriodResolver (propuesto)
    participant R as MetricsRepository (propuesto)
    participant DB as MySQL
    A->>C: summary(from, to, parent)
    C->>C: Autorizar ADMIN/SUPER_ADMIN
    C->>S: summary(filtros)
    S->>P: resolve(fechas, reloj, cobertura)
    P-->>S: Límites válidos y rango efectivo
    S->>R: querySummary(rango, padre, 20)
    R->>DB: Sumar por dimensiones conservadas
    DB-->>S: Rankings, sesiones y distribución
    S-->>A: Respuesta con zona y cobertura
```

### Cambios de persistencia/configuración

Completar índices si los planes de consulta lo justifican. Limpieza por fecha de negocio y lotes, estado de captura persistido. Retención de sesiones activas según D01. No usar borrado en cascada del catálogo hacia estadísticas.

### Tests necesarios

- **Períodos:** 7/30 días, meses de distinta longitud, año bisiesto, cambio de día argentino frente a UTC, rango invertido/futuro y cobertura parcial.
- **Reportes:** top 20 y desempates, niveles separados, todas las horas/días con ceros, ranking sin resultados sin duplicar total.
- **Historia MySQL:** renombrar y borrar sin visitas intermedias mantiene último nombre; baja no borra métricas; jerarquía anterior no se reclasifica.
- **Limpieza MySQL:** límite exacto de 12 meses, ejecución repetida y concurrente, no borrar sesión activa ni marcas requeridas por reintentos.
- **Seguridad:** anónimo rechazado, USER 403, ADMIN/SUPER_ADMIN permitidos. No filtrar sesiones o textos fuera del reporte autorizado.
- **Regresión:** mutaciones de catálogo conservan validaciones, bloqueos y política de borrado existentes.

### Qué NO queda probado

**NO PROBADO:** rendimiento con tráfico real y comportamiento visual.

**RIESGO:** consultas lentas o mantenimiento demasiado costoso al crecer; interfaz puede representar mal números correctos.

**TRATAMIENTO:** verificar planes de consultas con datos representativos en esta tanda; visual T4, medición del entorno en T5. Carga masiva queda fuera.

### Commit sugerido

`metricas: consultar reportes y conservar historia` — reportes, integración de dimensiones, limpieza y pruebas. Si se divide para revisión: primero historia/limpieza, luego reportes, cada uno con sus pruebas; sin incluir panel.

### Criterio de cierre

- [ ] Reportes reproducibles con datos conocidos y permisos comprobados.
- [ ] Historia y limpieza verificadas en MySQL real.
- [ ] Mutaciones de catálogo no regresan; índices evaluados.
- [ ] Riesgos y pruebas faltantes registrados.

### Resultado de ejecución

**Estado** COMPLETA · 2026-11-20, con validación local de backend y MySQL 8.4.

**Cambios realizados** Reporte administrativo con cobertura, totales, rankings y distribuciones. Sincronización transaccional de nombres y rutas históricas, limpieza por lotes y migración V16 de índices.

**Verificación** La suite completa ejecutó 721 pruebas y registró una aserción de `EXPLAIN` demasiado estricta y un cierre forzado de Surefire. Tras ajustar la aserción, el empaquetado dirigido pasó 89 pruebas y generó el JAR. Incluyó permisos, reportes, historia y retención concurrente en MySQL.

**Riesgos y decisiones** Se confirmó la semántica de `retainedFrom` y el uso de bloqueos compartidos breves en captura. La carga real, la ejecución programada en el entorno de destino y la activación de captura corresponden a T5. La investigación del cierre de Surefire en la suite completa queda abierta.

[Informe de ejecución de T3](resultado-tanda-3.md) con el registro técnico, incidentes, pruebas y checklist.

## Tanda T4 — Panel administrativo

**Objetivo:** mostrar las métricas acordadas con etiquetas precisas y navegación por jerarquía.

**Depende de:** T2 y T3.

### Mapa de código

```text
[MODIFICADO] FE/src/app/AppRouter.jsx: AppRouter()
[MODIFICADO] FE/src/app/AppLayout.jsx: AppLayout()
└─ ruta/enlace /app/admin/metrics, ADMIN/SUPER_ADMIN
    ↓
[NUEVO] FE/src/metrics/pages/MetricsDashboardPage.jsx
└─ MetricsDashboardPage() [PROPUESTO]: filtros, estados y selección de padre
    ↓
[MODIFICADO, creado en T2] FE/src/metrics/metricsService.js
└─ getSummary(filters, {signal}) [PROPUESTO]
    ↓ apiRequest(...) → MetricsReportController.summary(...)
```

### Clases/archivos nuevos

`FE/src/metrics/components/MetricsRanking.jsx`, `SearchCloud.jsx`, `SessionDistribution.jsx` y `FE/src/metrics/metrics.css`, todos propuestos: presentación y tablas accesibles. No duplicar reglas de conteo dentro de componentes visuales.

### Flujo de la tanda

```mermaid
sequenceDiagram
    actor A as Administrador
    participant P as MetricsDashboardPage (propuesto)
    participant F as metricsService (propuesto)
    participant B as MetricsReportController (propuesto)
    A->>P: Seleccionar período o padre
    P->>F: getSummary(filters, signal)
    F->>B: GET summary, credenciales
    B-->>P: Datos y cobertura
    P-->>A: Nube, tablas, barras y sesiones
    Note over P: Cancelar respuesta obsoleta al cambiar filtros
```

### Tests necesarios

- **Componentes:** default 30 días, accesos rápidos y fechas; nube y tabla presentan los mismos valores; etiquetas de sesiones y cobertura; top 20 y navegación a dos niveles.
- **Estados:** carga, vacío, error y respuesta fuera de orden; error no aparece como cero.
- **Acceso y accesibilidad:** USER sin enlace y ruta bloqueada; teclado, nombres accesibles y cantidades disponibles sin depender de color/tamaño de nube.
- **Build/regresión:** navegación administrativa existente y render responsivo; `npm test`, lint y build.

### Qué NO queda probado

**NO PROBADO:** entrega real desde el navegador hasta MySQL por probar componentes con respuestas simuladas; todas las combinaciones de pantallas/navegadores.

**RIESGO:** desacuerdo entre contratos reales o problemas visuales no cubiertos.

**TRATAMIENTO:** recorrido integral y revisión visual de escritorio/móvil en T5; matriz extensa fuera de V1.

### Commit sugerido

`metricas: agregar panel administrativo` — pantalla, componentes, estilos, rutas y pruebas.

### Criterio de cierre

- [ ] Todos los indicadores y filtros acordados presentes, sin ampliar alcance.
- [ ] Cifras legibles, etiquetas correctas y cobertura visible.
- [ ] Permisos de UI comprobados además de API de T3.
- [ ] Tests, lint y build con resultados documentados; riesgos restantes explícitos.

### Resultado de ejecución

**Estado** COMPLETA · 2026-11-20, con validación local del frontend y datos simulados en navegador.

**Cambios realizados** Se incorporó el panel para `ADMIN` y `SUPER_ADMIN` con períodos, cobertura, totales, nube de términos, rankings y distribuciones de sesiones. La exploración de subcategorías parte de los padres visibles en el Top 20, según la decisión confirmada.

**Verificación** 428 pruebas de frontend, lint y build exitosos. Edge verificó el render a 360 y 1280 píxeles, los nombres y cantidades accesibles y la navegación por los dos niveles con teclado. La verificación integral con MySQL corresponde a T5.

[Informe de ejecución de T4](resultado-tanda-4.md) con registro técnico, incidentes, pruebas y checklist.

## Tanda T5 — Verificación integral y preparación operativa

**Objetivo:** demostrar la cadena completa con cifras esperadas y documentar habilitación, límites y recuperación.

**Depende de:** T4.

### Mapa de código

```text
[NUEVO] BE/src/test/java/com/ashenox/starter/metrics/MetricsBrowserIT.java
└─ escenario integral [PROPUESTO]: Spring HTTP + MySQL aislado
    ↓
[NUEVO] FE/e2e/metrics-lifecycle.mjs
└─ recorrido Playwright [PROPUESTO]: público → panel → fallos y pestañas
    ↓
[MODIFICADO] FE/e2e/README.md
└─ requisitos, comando y resultados esperados del recorrido
```

### Clases/archivos nuevos

Los dos ejecutores del mapa y pruebas MySQL de métricas que completen escenarios integrales. Actualizar este plan con resultados reales y procedimientos. No agregar dependencias de navegador si las existentes son suficientes.

### Flujo de la tanda

```mermaid
sequenceDiagram
    participant T as MetricsBrowserIT (propuesto)
    participant N as metrics-lifecycle.mjs (propuesto)
    participant R as React real
    participant B as Spring HTTP
    participant DB as MySQL aislado
    T->>DB: Base limpia y Flyway
    T->>B: Iniciar aplicación con reloj/datos controlados
    T->>N: Ejecutar recorrido
    N->>R: Buscar, visitar, recargar y abrir dos pestañas
    R->>B: Captura real
    B->>DB: Persistir agregados
    N->>R: Autenticarse y abrir panel
    R->>B: Consultar reporte
    B-->>N: Cifras esperadas visibles
    T->>DB: Verificar estado persistido
    T->>T: Cerrar recursos y registrar resultado
```

### Tests necesarios y escenario numérico de aceptación

Preparar dos productos P1/P2 y una categoría C con subcategorías S1 y S2, donde S2 depende de S1. Usar sesiones públicas A/B independientes, reloj controlable y datos aislados.

| Acción | Resultado esperado |
| --- | --- |
| A envía `CEMENTO` y luego `cemento`, ambas con resultados | Grupo `cemento`: 2 búsquedas, 0 vacías. |
| A envía un término sin resultados | Total global de búsquedas: 3; vacías: 1. |
| A pagina, recarga resultados y entra por URL con q | No aumenta búsquedas. |
| A abre P1 dos veces, cambia variante y refresca carrito | P1: 1; las acciones técnicas no suman. |
| A visita S2 y luego S1 | C: 1, S1: 1, S2: 1. |
| B abre P1, P2 y visita C | P1: 2, P2: 1; C: 2, S1: 1, S2: 1. |
| Consultar antes de crear otra sesión | Sesiones iniciadas: 2; distribuidas en hora/día del inicio. |
| A abre otra pestaña antes del corte | Sigue 2 sesiones; las vistas previas no vuelven a sumar. |
| Pasan 30 minutos sin actividad y A vuelve | Nueva sesión: total 3; visitar P1 ahora lo lleva a 3. |
| Empleado autenticado con sesión de métricas independiente E abre P1 | Cuenta como cualquier visitante: sesiones 4 y P1 4; su rol no lo excluye. |
| E cierra e inicia sesión de autenticación antes de 30 minutos de inactividad y vuelve a P1 | Conserva sesión de métricas; sesiones 4 y P1 4. |
| Navegador bloquea cookie de métricas | Navegación disponible, sin nuevos contadores. |
| Credencial de acceso vencida, inválida o sesión revocada en rutas públicas seleccionadas | Catálogo y captura permiten continuar como anónimo con cookie de métricas válida; rutas privadas mantienen el rechazo. |

El reloj de pruebas debe permitir avanzar sin esperar 30 minutos reales. Si D01 usa reloj en navegador y servidor, controlar ambos de manera coherente.

Complementar con respuesta perdida tras commit, caída de métricas, dos primeras pestañas simultáneas, medianoche, limpieza y nombre de entidad borrada. El recorrido que necesita navegador/Docker debe **fallar explícitamente si falta infraestructura**, no pasar silenciosamente sin ejecutarse.

Comandos previstos desde las carpetas respectivas:

```powershell
# BE: Java 21 y Docker disponibles
.\mvnw.cmd test
.\mvnw.cmd package
# Solo cuando exista el ejecutor propuesto y se haya documentado su configuración:
.\mvnw.cmd '-Dtest=MetricsBrowserIT' test

# FE: dependencias instaladas; npm ci solo cuando sea necesario
npm test
npm run lint
npm run build
```

Revisar informes de tests para distinguir ejecutados, omitidos y fallidos. El comando del nuevo recorrido deberá quedar confirmado en `e2e/README.md`, siguiendo el patrón de infraestructura existente sin reutilizar cuentas ni bases locales de trabajo.

### Preparación operativa

- Documentar habilitación/deshabilitación de captura y persistencia de fecha inicial; deshabilitar detiene nuevos registros, no borra historia.
- Confirmar zona, retención y limpieza en el entorno de destino; observar errores, duplicados descartados, latencia y crecimiento sin registrar contenido sensible.
- Comprobar que captura apagada o averiada no afecta catálogo/WhatsApp.
- Revisión manual en un entorno de prueba con navegador y móvil/viewport reducido; no contaminar cifras productivas con carga de prueba.
- No ejecutar despliegue ni habilitar producción como parte de este plan documental. Registrar una comprobación del entorno después del despliegue cuando se autorice ese trabajo.

### Qué NO queda probado

**NO PROBADO:** tráfico productivo real, alta carga, todas las extensiones/navegadores, comportamiento cross-device, exactitud frente a clientes maliciosos y disponibilidad de infraestructura externa.

**RIESGO:** subregistro, abuso y degradación a volúmenes no ensayados.

**TRATAMIENTO:** aceptar pérdida acotada y límites de V1; observar destino después del despliegue. Si aparecen volúmenes o abuso relevantes, abrir trabajo separado; no ampliar silenciosamente esta tanda.

### Commit sugerido

`metricas: validar recorrido integral y documentar operacion` — pruebas end-to-end, guía y resultados. Correcciones de defectos deben incluir su regresión y referencia a incidente; no esconder cambios de contrato dentro del commit de pruebas.

### Criterio de cierre

- [ ] Escenario numérico demostrado desde navegador y MySQL.
- [ ] Concurrencia, fallos de red, permisos y regresión verificados.
- [ ] Suites ejecutadas/omitidas distinguidas; ningún fallo presentado como validación plena.
- [ ] Revisión visual y preparación operativa registradas.
- [ ] Incidentes, pruebas faltantes y riesgos residuales explícitos.
- [ ] Resultado local separado de validación del entorno de destino.

### Resultado de ejecución

**Estado** PARCIAL · 2026-11-22. Métricas implementadas y validadas localmente. Fallos intermitentes de limpieza de imágenes dejaron sin validar el empaquetado general con pruebas.

**Cambios realizados** Se amplió `MetricsBrowserIT` con el recorrido T5 y se restauró el apagado de captura por defecto. La variable `METRICS_BOOTSTRAP_KEY` tiene precedencia sobre el alias `METRIC_KEY`.

**Verificación** Los dos recorridos de navegador pasaron con Edge y MySQL 8.4. El panel y MySQL coincidieron en 4 sesiones, 3 búsquedas, 1 sin resultados, P1=4, P2=1, C=2, S1=1 y S2=1. Pasaron 725 pruebas de backend y 428 de frontend, lint y build. Las corridas de `package` con pruebas se detuvieron en el módulo de imágenes y se generó el JAR con `-DskipTests`.

**Operación** La habilitación, el apagado, la retención y el seguimiento quedaron documentados para la puesta en marcha autorizada. La verificación del entorno de destino queda prevista para después del despliegue.

[Informe de ejecución de T5](resultado-tanda-5.md) con el escenario por etapas, pruebas, incidentes y checklist.

## 8. Protocolo global de incidentes y resultados

Ante fallo relevante usar este registro, sin cambiar silenciosamente expectativas para obtener verde:

```text
INC-XXX — Nombre
Tanda:
Contexto:
Test/comportamiento afectado:
Esperado:
Obtenido:
Clasificación: implementación / test / contrato / infraestructura / datos / desconocida
Causa: confirmada o hipótesis
Resolución:
Código productivo modificado: sí/no
Tests modificados: sí/no
Configuración/migraciones modificadas: sí/no
Resultado posterior: PASS / FAIL / PENDIENTE
Riesgo o aprendizaje:
```

Si el comportamiento esperado sigue siendo correcto, corregir la implementación. Si cambiarlo contradice el contrato, registrar una nueva **DECISIÓN PENDIENTE** y detener la parte afectada conforme al prompt de ejecución. No empezar la tanda siguiente automáticamente.

Al ejecutar cada tanda, conservar su planificación y completar debajo: cambios realizados, diferencias, tests/comandos y resultados, incidentes, faltantes, riesgos, decisiones nuevas y estado `COMPLETA`, `PARCIAL` o `BLOQUEADA`. No basta con compilar o tener tests parciales verdes. T0 se ejecutó documentalmente y T1 implementó y verificó el backend localmente, con captura apagada. Ver sus informes para hallazgos y verificaciones.

## 9. Flujo total acumulado

```text
IMPLEMENTADO, comprobado por lectura de código
Catálogo público → búsquedas/filtros → fichas → carrito → enlace WhatsApp
Autenticación y roles → administración del catálogo

DISEÑO CERRADO EN T0
Contrato técnico de §6.1 y ejemplos de aceptación documentados

IMPLEMENTADO EN T1, validado localmente con captura apagada
Sesiones y confirmación backend → ingestión atómica → MySQL
Búsqueda resuelta → captura aislada; JWT público y CSRF verificados

FLUJO COMPLETO, pendiente de integrar y validar en T2–T5
Sesión de métricas compartida entre pestañas, incluido personal
  → acción deliberada/carga visible correcta
  → evento identificado y reintento acotado
  → Spring: identidad + validación + deduplicación
  → MySQL: transacción de marcas temporales y agregados
  → reportes por período y jerarquía histórica
  → panel ADMIN/SUPER_ADMIN
  → limpieza de 12 meses y supervisión operativa
  → recorrido integral probado y resultados documentados
```

## 10. Resumen final

### Orden de implementación

T0 cierra detalles técnicos; T1 crea la base transaccional; T2 instrumenta el público y T3 prepara reportes/historia/limpieza; T4 integra el panel; T5 demuestra resultados y deja documentada la operación. No ejecutar tandas durante la creación de este archivo.

### Acuerdos y detalles pendientes

D01: cookie independiente y estado temporal en servidor; sin cookie fiable no medir. D02: servicio backend registra la búsqueda al resolverla, con identidad por envío. D03: eliminada al incluir empleados. T0 cerró coordinación, caducidades, transporte, límites, aislamiento de fallos y rutas públicas en §6.1. T1 implementó y validó el backend localmente; la integración restante y validación integral siguen pendientes en T2–T5.

### Riesgos globales

Pérdida aceptada por cierres/red; tráfico automatizado y eventos falsificados no eliminados completamente; crecimiento de términos distintos; datos personales introducidos accidentalmente en búsquedas; coste de deduplicación temporal; cambios de catálogo que requieren conservar dimensiones; compatibilidad entre pestañas; subregistro sin cookie fiable o por fallos de captura; influencia del personal en las cifras; búsquedas resueltas cuya respuesta no llegó al navegador; confusión entre sesiones y personas. Evitar conservar datos no necesarios, proteger reportes y no prometer precisión absoluta.

### Validación final

Demostrar con datos conocidos que una búsqueda o vista válida incrementa exactamente lo acordado, repeticiones técnicas no inflan los números, las pestañas comparten sesión, empleados autenticados cuentan en público, la historia sobrevive a cambios del catálogo y el panel coincide con MySQL. Los fallos de métricas no interrumpen el ecommerce. La validación local no certifica el despliegue ni permite recuperar historia anterior al inicio de captura.
