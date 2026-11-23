# Sprint 9 · Resultado de la tanda 5 de Combos

**Estado** · **COMPLETA** el 23 de noviembre de 2026. Árbol inicial limpio en `665921a`. La API pública verificada en la tanda 3 proporcionó los contratos de listado y ficha. [Resultado de la tanda 3](resultado-tanda-3-combos.md)

## Cambios realizados

- Inicio muestra hasta seis combos en una cuadrícula entre Ofertas y Categorías. El bloque se oculta cuando la respuesta exitosa está vacía. Una consulta fallida admite reintento independiente.
- El menú de escritorio y el desplegable móvil ofrecen **Combos** después de **Nuestras Ofertas**. `/combos` muestra páginas de veinte promociones en el orden de la API. Un enlace a una página retirada vuelve a la primera y reemplaza la entrada del historial.
- `/combos/:id` muestra la portada inicial, galería, descripción y precio orientativo por combo. Una ficha retirada presenta **Combo no disponible** y un enlace al listado. Los fallos de red o servidor permiten reintentar.
- Las tarjetas y la ficha presentan solo información de exhibición. El plan asigna carrito mixto y presupuesto a la tanda 6. El buscador consulta productos y la ficha de combo queda excluida de `PRODUCT_VIEW`.

## Diferencias respecto del plan

El alcance funcional coincide con el plan y con las decisiones acordadas de cuadrícula adaptable, reintento y regreso a la primera página. `services/endpoints.js` y `public/public.css` completan el mapa de archivos original para centralizar las rutas de API y reutilizar los estilos del sitio. Como decisión de implementación, un parámetro de página inválido vuelve a `/combos` y un ID fuera del formato admitido muestra **Combo no disponible**. [Plan de implementación](plan-implementacion-combos.md#tanda-5--inicio-listado-y-ficha-pública)

**Corrección posterior al cierre** · Los SKU del combo quedaron reservados para el panel y su API administrativa. Se retiró `skus` de `PublicComboDetailResponse` y se quitó su presentación de la ficha pública. El plan de WhatsApp para combos incluye nombre y cantidad. Pasaron 26 pruebas dirigidas de backend, incluidas HTTP, permisos y MySQL, y las 459 pruebas del frontend. La primera corrida del backend requirió una clave efímera de prueba para arrancar el contexto de métricas. El volumen y los resultados originales de la tanda se registran debajo.

## Registro técnico de cambios

Las rutas de aplicación y de pruebas se indican a partir de `Frontend/react-starter/src`.

| Flujo | Archivo y estado | Símbolos, propósito y dependencias |
| --- | --- | --- |
| Inicio | [`public/HomePage.jsx`](../../Frontend/react-starter/src/public/HomePage.jsx) · modificado | `HomePage` monta `HomeCombos` entre Ofertas y Categorías. `HomeCombos` llama a `getPublicCombos(0, 6)`, distingue carga, vacío y error, y renderiza `ComboCard` conservando el orden recibido. |
| Tarjeta | [`public/ComboCard.jsx`](../../Frontend/react-starter/src/public/ComboCard.jsx) · nuevo | `ComboCard` usa `primaryThumbnailUrl`, `nombre` y `precioReferencia` del resumen público. Usa `formatPrice` y un enlace de React Router para abrir la ficha. Inicio y listado comparten el componente. |
| Listado | [`public/CombosPage.jsx`](../../Frontend/react-starter/src/public/CombosPage.jsx) · nuevo | `CombosPage` lee `page` de la URL y `updatePage` actualiza el historial. `ComboResults` consulta `getPublicCombos(page, 20)`, muestra sus estados y usa `totalPages` para detectar páginas retiradas. |
| Ficha | [`public/ComboDetailPage.jsx`](../../Frontend/react-starter/src/public/ComboDetailPage.jsx) · nuevo | `ComboDetailPage` toma el ID de React Router y `ComboDetail` consulta `getPublicCombo`. La página usa el estado de `ApiClientError` para resolver el `404` mediante `UnavailableCombo`. `ComboGallery` conserva el orden recibido, selecciona la portada y usa `GalleryPhoto` para las versiones detalle y miniatura y sus reemplazos. |
| Menús y rutas | [`public/CategoryNavigation.jsx`](../../Frontend/react-starter/src/public/CategoryNavigation.jsx) y [`app/AppRouter.jsx`](../../Frontend/react-starter/src/app/AppRouter.jsx) · modificados | `DesktopCategoryNavigation` cierra el desplegable de categorías al llegar a Combos. `MobileCategoryNavigation` cierra el menú y devuelve el foco al disparador. `AppRouter` incorpora listado y ficha dentro de `PublicLayout`. |
| Cliente HTTP | [`public/publicService.js`](../../Frontend/react-starter/src/public/publicService.js) y [`services/endpoints.js`](../../Frontend/react-starter/src/services/endpoints.js) · modificados | `getPublicCombos` y `getPublicCombo` usan `ENDPOINTS.PUBLIC.COMBOS` y `COMBO(id)`. Reutilizan `apiRequest` con `retryAuth: false` y propagan `AbortSignal`. Al desmontarse el componente o cambiar la consulta, la vista aborta y descarta el resultado anterior. |
| Presentación | [`public/public.css`](../../Frontend/react-starter/src/public/public.css) · modificado | Los selectores de combos reutilizan la cuadrícula, las tarjetas, la galería y los botones públicos. Agregan el estado activo de los menús, foco dentro de elementos recortados y conservación de saltos de línea de la descripción. |

**Inventario** · Tres componentes React exportados nuevos, con seis componentes privados dentro de sus módulos y de Inicio. Se modificaron seis archivos de aplicación existentes y cinco de pruebas. El backend aporta dos clases reutilizadas, `PublicComboController` y `PublicComboService`, y cuatro DTO reutilizados, `PublicComboPageResponse`, `PublicComboSummaryResponse`, `PublicComboDetailResponse` y `ComboImageResponse`. Clases Java, DTO, servicios y controladores nuevos · **0**. La lectura anónima usa los permisos GET de la tanda 3 para `/api/public/combos` y `/api/public/combos/{id}`.

**Responsabilidad única** · `ComboCard` presenta un resumen y `publicService` concentra las solicitudes HTTP. `CombosPage` controla la URL y `ComboResults` consulta y presenta esa página. `ComboGallery` gestiona la selección de fotos. Un hook de consulta común se puede reconsiderar si aparecen más vistas que necesiten compartir políticas de reintento, cancelación y caché.

## Volumen del cambio

`git diff --numstat` sobre el árbol limpio inicial, con `git diff --no-index --numstat` para cada archivo nuevo de aplicación. El recuento excluye este informe y el renglón de resultado del plan.

| Grupo | Archivos nuevos | Archivos modificados | Líneas agregadas | Líneas eliminadas |
| --- | ---: | ---: | ---: | ---: |
| Aplicación | 3 | 6 | 247 | 5 |
| Pruebas | 0 | 5 | 231 | 12 |
| Documentación fuera del resultado de ejecución | 0 | 0 | 0 | 0 |
| **Total** | **3** | **11** | **478** | **17** |

## Tests ejecutados y resultados

| Categoría | Comando o conjunto | Evidencia y resultado |
| --- | --- | --- |
| Línea base | Cuatro suites dirigidas de catálogo público, servicio, carrusel y router de productos antes de editar | **64 pruebas exitosas**. Valida el punto de partida del flujo público. |
| Unitarios | `publicService.test.js`, incluido en `npm.cmd test` | **3 casos nuevos exitosos**. Verifican el contrato de los dos GET, tamaños 6 y 20 y propagación de `AbortSignal`. |
| Integración de React | `PublicPages.test.jsx`, incluido en `npm.cmd test` | **11 casos nuevos exitosos**. Cubren orden, límite, carga, vacío, error y reintento, historial, página retirada, ficha directa, galería, imagen de reemplazo y separación del buscador y las métricas. Las pruebas existentes de ambos menús verifican el acceso y el foco. |
| Respuestas tardías | Dos de los 11 casos de integración de React | **PASS**. El cambio de página o de ID aborta la consulta anterior. Una respuesta tardía no reemplaza la vista vigente. |
| Regresión | `npm.cmd test`, ejecución final sin el build en paralelo | **459 pruebas exitosas en 48 archivos**, incluidas las 445 existentes. |
| Análisis estático y artefacto | `npm.cmd run lint` y `npm.cmd run build` | **PASS** en ambas verificaciones finales. El build generó `dist`. |

### Tests fallidos durante la ejecución

Cuatro casos existentes agotaron su tiempo durante la corrida con el build en paralelo. Los cuatro pasaron en la repetición completa. El incidente detalla los casos y las condiciones de ejecución.

### Tests faltantes

Las comprobaciones de React y del cliente HTTP previstas para esta tanda se implementaron y ejecutaron. La integración con infraestructura sigue el criterio de la tanda 7.

| Comportamiento pendiente | Motivo | Riesgo e impacto potencial | Verificación prevista |
| --- | --- | --- | --- |
| Apertura del enlace compartido desde una sesión anónima en el entorno de destino, carga y retirada con backend real, y entrega de fotos | Las pruebas de la tanda 5 montan React con el servicio HTTP simulado. La tanda 7 reúne el entorno integrado. | Una reescritura del alojamiento, el contrato desplegado o CloudFront podrían impedir abrir una ficha o cargar sus fotos aunque las pruebas locales pasen. | Abrir `/combos/:id` desde una sesión nueva en el recorrido integral y comprobar listado, detalle, retiro y fotos en staging. |
| Apariencia y foco visibles al cambiar de ancho de pantalla en un navegador real | Los casos de menú y galería se ejecutaron en jsdom. | Los puntos de corte, el desborde de texto o el contorno de foco podrían verse afectados en una pantalla angosta. | Incluir menú, cuadrícula y galería en el recorrido de navegador de la tanda 7. |

## Incidentes

### INC-COMBO-18 · Lint del encabezado dinámico de la tarjeta

| Dato | Registro |
| --- | --- |
| Contexto | Primera ejecución de `npm.cmd run lint`. |
| Test/comportamiento afectado | Análisis estático del nivel de encabezado parametrizado en `ComboCard`. |
| Esperado | El encabezado usa `h3` en Inicio y `h2` en el listado y pasa lint. |
| Obtenido | ESLint informó `no-unused-vars` para `Heading`. |
| Clasificación | Defecto de implementación detectable por análisis estático. |
| Causa | La forma desestructurada solo referenciaba `Heading` mediante JSX y la regla del repositorio lo marcó como parámetro sin uso. |
| Resolución | `ComboCard` crea el encabezado con `createElement(heading, null, combo.nombre)` y conserva el nivel asignado. |
| Código productivo modificado | Sí, `ComboCard.jsx`. |
| Tests modificados | No. |
| Configuración/migraciones modificadas | No. |
| Resultado posterior | **PASS** en lint, build y suite completa. |
| Riesgo o aprendizaje derivado | Verificar con el lint del repositorio los componentes que reciben etiquetas JSX dinámicas. |

### INC-COMBO-19 · Tiempos agotados con el build y Vitest simultáneos

| Dato | Registro |
| --- | --- |
| Contexto | Repetición de `npm.cmd test` en paralelo con `npm.cmd run build` tras corregir el lint. |
| Test/comportamiento afectado | `CharacteristicForm.test.jsx` (límite de 160 caracteres y error de campo), `ComboManagementPage.test.jsx` (borrador, galería, publicación, pausa y reactivación), `MetricsDashboardPage.test.jsx` (período inicial, totales y distribuciones) y `CategoryManagementPage.test.jsx` (edición y reemplazo de una clave desconocida). |
| Esperado | Completar sus aserciones dentro del límite de cinco segundos por caso. |
| Obtenido | Cuatro errores `Test timed out in 5000ms`, sin una aserción funcional fallida. La corrida obtuvo 455 éxitos de 459 y el build terminó correctamente. |
| Clasificación | Entorno de ejecución. |
| Causa probable | Contención de recursos durante la ejecución simultánea. La repetición aislada completó los 459 casos en 22,21 segundos. |
| Resolución | Volver a ejecutar `npm.cmd test` después del build con la misma configuración y expectativas. |
| Código productivo modificado | No. |
| Tests modificados | No. |
| Configuración/migraciones modificadas | No. |
| Resultado posterior | **PASS**, 459 de 459 en 48 archivos. |
| Riesgo o aprendizaje derivado | Las corridas simultáneas pueden volver a agotar el límite en pruebas de interacción bajo carga. |

## Riesgos residuales

La evidencia local cubre las rutas montadas en React, la lógica y los contratos simulados. La disponibilidad de las rutas profundas y de las imágenes en el entorno de destino queda sujeta a la verificación integral descrita arriba.

## Decisiones pendientes descubiertas

Ninguna que requiera cambiar el contrato, los permisos o el diseño acordado para la tanda 5.

## Archivos modificados

- **Aplicación** · Nueve archivos enumerados en el registro técnico, con tres altas y seis modificaciones.
- **Pruebas** · Modificados `public/PublicPages.test.jsx`, `public/publicService.test.js`, `public/AboutPage.test.jsx`, `public/CampaignCarousel.test.jsx` y `public/ContactPage.test.jsx`. Las primeras dos suites cubren el flujo nuevo. Las otras tres actualizan el servicio simulado para sus recorridos de Inicio.
- **Documentación** · Nuevo `resultado-tanda-5-combos.md` y actualización del renglón de resultado de la tanda 5 en `plan-implementacion-combos.md`.

## Cierre

```text
[x] Inicio ubica hasta seis combos entre Ofertas y Categorías y distingue carga, vacío, error y éxito.
[x] Menús de escritorio y móvil ofrecen el acceso después de Ofertas y verifican el foco por teclado.
[x] Listado pagina de a veinte, conserva historial y vuelve a la primera página ante un enlace fuera de rango.
[x] Ficha directa muestra portada, fotos, composición y precio, y distingue un 404 de un fallo recuperable.
[x] Buscador y métricas de productos conservan su comportamiento con un ID coincidente.
[x] Suite completa, lint, build y revisión del diff final completados.
[ ] Recorrido con navegador, backend real y CloudFront programado para la tanda 7.
```

Para la revisión humana, priorizar la recuperación de enlaces paginados, la diferencia entre `404` y fallo de red en la ficha, y el recorrido de foco al cerrar el menú móvil.
