# Tanda 4 — Panel administrativo de métricas

**Estado** COMPLETA · 2026-11-20. Validación local del frontend.

## Cambios realizados

- `ADMIN` y `SUPER_ADMIN` pueden abrir `/app/admin/metrics` desde el menú administrativo. El panel consume el reporte de T3 con las credenciales de la sesión.
- El período inicial es de 30 días y se toma del servidor. Hay accesos rápidos de 7 y 30 días, 6 y 12 meses, y un rango manual inclusivo. El panel muestra zona, inicio de captura, primer día conservado y períodos solicitado y efectivo. Distingue cobertura parcial, período fuera de cobertura y captura sin iniciar de los ceros devueltos para un período cubierto.
- El panel muestra los totales de búsquedas, búsquedas sin resultados y sesiones iniciadas. Presenta la nube y tabla de términos con las mismas cantidades, el ranking de términos sin resultados y los rankings de productos, categorías y subcategorías. Las visitas se etiquetan como sesiones que visitaron cada entidad. Las distribuciones conservan las 24 horas y los 7 días, de lunes a domingo.
- La exploración baja hasta el segundo nivel desde los padres visibles y mantiene el período al entrar o subir. Al cambiar el período se vuelve al ranking de categorías. Las solicitudes reemplazadas se abortan y el panel descarta sus respuestas tardías. En caso de error ofrece reintentar y, si falla una rama, volver a categorías con las mismas fechas.

## Diferencias respecto del plan

- Se agregaron `metricsPeriods.js` y `metricsFormat.js` para aislar la aritmética del calendario y el formato visible. La comprobación responsiva y de teclado quedó en un ejecutor Playwright reproducible con respuestas simuladas. Sigue el patrón de Vite de las pruebas del repositorio y usa las dependencias instaladas.
- Antes de implementar se contrastó el reporte de T3 con el caso de MySQL donde una visita al hijo después de medianoche conserva la ruta histórica aunque el padre haya contado el día anterior. Se confirmó que el panel ofrece los padres visibles en el Top 20. El explorador navega por ese ranking y el endpoint conserva la semántica histórica de T3.

## Registro técnico de cambios

Las rutas de la tabla son relativas a `Frontend/react-starter`.

| Capa y archivo | Cambio y dependencias directas |
| --- | --- |
| Modificados · `src/app/AppRouter.jsx`, `src/app/AppLayout.jsx` | `AppRouter` agrega la ruta al grupo de `ProtectedRoute` que admite `ADMIN` y `SUPER_ADMIN`. `AppLayout` agrega el enlace «Métricas» dentro de la misma regla de roles del menú. El guard existente redirige a `USER` al perfil y al visitante anónimo al login. `AdminAccess.test.jsx` comprueba montaje, enlace y ausencia de consultas cuando el acceso se deniega. |
| Modificados · `src/services/endpoints.js`, `src/metrics/metricsService.js` | `ENDPOINTS.ADMIN.METRICS_SUMMARY` centraliza la URL. `getSummary` recibe fechas, IDs y señal opcionales, envía solo los filtros de la API y usa el manejo de credenciales y errores de `apiRequest`. Un cuerpo ilegible o sin las listas requeridas se presenta como error de consulta. |
| Agregado · `src/metrics/pages/MetricsDashboardPage.jsx` | `MetricsDashboardPage` coordina filtros, estado de consulta y cancelación. `applyPeriod`, `applyDates` y `selectPath` controlan los cambios de período y rama. `CategoryRanking` muestra la ruta y lleva el foco al encabezado al cambiar de nivel. `Coverage` y `Totals` presentan los campos y agregados del DTO existente, y `RequestError` muestra errores HTTP y su referencia. |
| Agregados · `src/metrics/metricsPeriods.js`, `src/metrics/metricsFormat.js` | `businessDay` y `quickRange` obtienen el día de Buenos Aires y aplican las reglas de días inclusivos y fin de mes. `formatDate` conserva la fecha civil del reporte y `formatCount` usa formato numérico argentino. |
| Agregados · `src/metrics/components/MetricsRanking.jsx`, `src/metrics/components/SearchCloud.jsx`, `src/metrics/components/SessionDistribution.jsx`, `src/metrics/metrics.css` | `MetricsRanking` comparte tablas semánticas y acciones por fila. `SearchCloud` recibe los mismos términos y cantidades que la tabla, que ofrece la lectura accesible. `SessionDistribution` presenta los intervalos de la API con etiquetas y cifras visibles junto a barras decorativas. Los estilos reutilizan los colores de administración y ajustan las columnas y los textos largos al ancho disponible. |
| Agregados · `src/metrics/metricsPeriods.test.js`, `src/metrics/metricsService.test.js`, `src/metrics/pages/MetricsDashboardPage.test.jsx`, `e2e/metrics-dashboard.mjs`. Modificado · `src/admin/AdminAccess.test.jsx` | Las pruebas ejercitan el calendario, el contrato HTTP del cliente y el comportamiento del panel y del router. El ejecutor de navegador arranca Vite, intercepta autenticación y reportes y comprueba geometría, cifras y foco en Edge. |

Se aplicó el principio de responsabilidad única. `getSummary` se ocupa del transporte, `quickRange` del calendario y `MetricsDashboardPage` de coordinar el estado. Los componentes de presentación reciben los datos ya agregados. La autorización se apoya en el guard existente del frontend y en la regla de T3 para `/api/admin/**`. El diff de T4 incluye frontend y documentación.

## Volumen del cambio

Diff respecto al árbol limpio inicial en `a406a2c`, incluidos los archivos nuevos. El conteo excluye este informe y el texto agregado bajo «Resultado de ejecución» en el plan vivo.

| Grupo | Líneas agregadas | Líneas eliminadas |
| --- | ---: | ---: |
| Código de aplicación | 547 | 0 |
| Pruebas | 448 | 1 |
| Documentación · fila de estado de T4 | 1 | 1 |
| Configuración y migraciones | 0 | 0 |

## Tests ejecutados y exitosos

| Categoría | Comando o cobertura | Resultado |
| --- | --- | --- |
| Unitarios y contrato HTTP | Calendario de Buenos Aires, cruce con UTC, 7/30 días, 6/12 meses y fin de mes bisiesto. GET sin fechas para el predeterminado, fechas e IDs en la consulta, credenciales, cancelación, 403 y respuesta inválida. | PASS |
| Componentes y concurrencia | Presets y fechas manuales, paridad de la nube y la tabla, Top 20, totales y distribuciones, etiquetas y cobertura, jerarquía con nombres históricos, foco, carga, vacío, reintento, retorno de una rama con error y descarte de una respuesta tardía. | PASS |
| Autorización de UI | Router y menú con `ADMIN`, `SUPER_ADMIN`, `USER` y anónimo. Se comprobó que los roles denegados no consultan el reporte. | PASS |
| Regresión de frontend | `npm test -- --maxWorkers=2`. Suite completa de React, incluida la navegación administrativa previa. Se hizo antes una corrida dirigida de 47 pruebas de métricas y navegación. | PASS · 428 pruebas en 46 archivos en la corrida final |
| Navegador | `node e2e/metrics-dashboard.mjs` con `METRICS_DASHBOARD_BROWSER_CHANNEL=msedge`. Respuestas simuladas, 360 y 1280 px, una y dos columnas, frases largas sin desborde, nombres y cantidades accesibles y navegación por teclado con foco en ambos niveles. | PASS · 2 anchos |
| Calidad y empaquetado | `npm run lint` y `npm run build`. ESLint terminó limpio y Vite generó `dist`. | PASS |

Para repetir la prueba de navegador desde `Frontend/react-starter` con Edge instalado, usar PowerShell.

```powershell
$env:METRICS_DASHBOARD_BROWSER_CHANNEL = 'msedge'
node e2e/metrics-dashboard.mjs
```

## Tests fallidos e incidentes

La corrida final de Vitest no registró fallos. Durante la verificación aparecieron dos incidentes resueltos.

### INC-T4-01 — Inicio de Edge en el sandbox

- **Contexto y comportamiento afectado** Primera ejecución de Playwright con Edge en el sandbox de Windows.
- **Esperado** El navegador inicia y ejecuta la revisión en los dos anchos.
- **Obtenido** Edge cerró antes de abrir una página. El log registró el cierre del canal de Crashpad.
- **Clasificación y causa** Infraestructura de pruebas. El mismo comando se ejecutó correctamente fuera del sandbox. La causa interna de Crashpad quedó sin determinar.
- **Resolución** Se repitió el comando fuera del sandbox con el mismo navegador.
- **Código productivo modificado** No. **Tests modificados** No. **Configuración o migraciones modificadas** No.
- **Resultado posterior** PASS en ambos anchos.
- **Riesgo o aprendizaje** El entorno de verificación debe permitir que Playwright inicie el navegador.

### INC-T4-02 — Lint del ejecutor responsivo

- **Contexto y comportamiento afectado** Primera corrida de ESLint que incluyó el ejecutor Playwright.
- **Esperado** El script pasa lint y consulta las dimensiones del documento dentro del navegador.
- **Obtenido** ESLint produjo tres errores `no-undef` por referencias directas a `getComputedStyle`, `document` y `window`.
- **Clasificación y causa** Defecto del ejecutor de pruebas. ESLint analiza el archivo como Node aunque Playwright ejecute el callback en la página.
- **Resolución** El callback obtiene el documento y la ventana desde el elemento inspeccionado. La prueba conserva las mismas aserciones.
- **Código productivo modificado** No. **Tests modificados** Sí, el ejecutor. **Configuración o migraciones modificadas** No.
- **Resultado posterior** PASS de lint y del recorrido Playwright.
- **Riesgo o aprendizaje** Los callbacks que se ejecutan en el navegador pueden obtener su contexto a partir del nodo recibido.

## Tests faltantes y riesgos residuales

- Las pruebas previstas para T4 quedaron ejecutadas. El panel se verificó con respuestas simuladas. La cadena desde la captura hasta MySQL y de regreso al panel, y la preparación para activar la captura, corresponden a T5. Una diferencia de contrato, credenciales o datos en la integración real podría impedir la consulta o alterar las cifras mostradas.
- La comprobación de navegador cubrió Edge, teclado y dos anchos. El comportamiento con otras combinaciones de navegador, viewport y tecnologías de asistencia queda sin verificar. T5 incluye la revisión en escritorio y móvil del entorno de prueba.
- El reloj del navegador aporta el día civil de Buenos Aires al aplicar accesos rápidos. Si está desajustado, el período puede desplazarse o la API puede rechazarlo por futuro. La carga inicial toma el período del servidor.
- Si un padre queda fuera del Top 20 o se contó fuera del período, su descendencia no se descubre desde el panel aunque T3 acepte la ruta histórica con los IDs. Esta limitación se confirmó para T4.

## Decisiones pendientes descubiertas

Ninguna. La decisión sobre el alcance del explorador se confirmó antes de implementar. El panel navega desde los rankings visibles y mantiene el contrato de T3.

## Archivos modificados

- Los archivos de código y pruebas se enumeran en el registro técnico.
- Se agregó este informe y se actualizó el estado y el resultado de T4 en el [plan de implementación](plan-implementacion-metricas-v1.md#tanda-t4--panel-administrativo).

## Checklist de cierre

- [x] Indicadores y filtros acordados presentes.
- [x] Cifras legibles, etiquetas correctas y cobertura visible.
- [x] Acceso de UI comprobado para los cuatro perfiles. T3 documenta las pruebas de autorización de API.
- [x] Suite de frontend, lint, build y revisión con navegador ejecutados y registrados.
- [x] Incidentes, límites y pruebas fuera de T4 documentados.

Revisión prioritaria antes de aprobar T5. Confirmar cómo se interpreta un período sin cobertura frente a uno con cero actividad y recorrer la jerarquía desde el Top 20 con sus límites acordados.
