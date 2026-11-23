# Sprint 9 · Resultado de la tanda 6 de Combos

**Estado** · **COMPLETA** el 23 de noviembre de 2026. Árbol inicial limpio en `6a90248`. La ficha pública y los endpoints de detalle estaban disponibles desde las tandas 3 y 5. [Plan de implementación](plan-implementacion-combos.md#tanda-6--carrito-mixto-y-whatsapp)

## Cambios realizados

- La ficha del combo permite elegir entre 1 y 9.999 unidades, agregar al carrito y pedir presupuesto. Al consultar, actualiza la ficha y usa el nombre vigente. Un `404` presenta **Combo no disponible** y un fallo transitorio permite reintentar con la misma cantidad.
- Las tarjetas de combos de Inicio ofrecen **Agregar al carrito**. Cada clic consulta la ficha vigente y suma una unidad sin salir de Inicio. La tarjeta confirma el agregado o informa que el combo fue retirado o que se puede reintentar.
- Las tarjetas de combos de Inicio usan menos espacio vertical entre la foto, el nombre, el precio y el botón. El mensaje de estado ocupa espacio cuando tiene contenido.
- El carrito admite productos, variantes y combos. Conserva las líneas guardadas en `glg-public-cart-v1`, acumula cantidades por línea y calcula el subtotal orientativo con el precio unitario vigente. Un producto y un combo con el mismo ID tienen identidades independientes.
- El panel revalida al abrirse y al pedir presupuesto. Si una línea fue retirada, la identifica y bloquea la apertura mientras siga retirada en el carrito. Si falla una consulta transitoria, conserva las líneas y ofrece reintentar. Los productos aún publicados conservan su aviso de disponibilidad.
- Cada combo ocupa un bloque de WhatsApp con nombre y cantidad. Los productos conservan la presentación y el SKU cuando corresponden. El texto omite precio, descripción, componentes y SKU internos del combo. La navegación al enlace acredita el inicio de la consulta.

## Diferencias respecto del plan

- Se aplicó la decisión acordada de revalidar e incluir las líneas agregadas mientras hay solicitudes pendientes. El presupuesto usa las cantidades vigentes y descarta respuestas de líneas quitadas. Al quitar la última línea, cerrar el panel o salir de la ficha durante una consulta pendiente se cancela la solicitud correspondiente y se cierra la pestaña provisional.
- Se incorporó el agregado desde las tarjetas de Inicio a pedido del usuario después de la primera entrega. `HomeCombos` habilita esa acción en la tarjeta compartida.
- Dentro del carrito, una cantidad válida se aplica mientras el campo tiene foco para que una respuesta concurrente pueda usarla. Si el valor queda fuera del rango, al salir del campo se muestra la última cantidad válida. Si la ficha renovada pierde la foto seleccionada, la galería vuelve a la portada disponible.
- Se ampliaron las pruebas de la tanda 5 que indicaban que la ficha carecía de acciones de presupuesto. El aviso de retiro y su prueba pasan a mencionar artículos para incluir ambos tipos de línea. Backend, permisos, contratos HTTP, migraciones y métricas específicas de combos conservan el alcance definido.

## Registro técnico de cambios

| Flujo | Archivo y estado | Símbolos, propósito y dependencias |
| --- | --- | --- |
| Persistencia e identidad | [`cart.jsx`](../../Frontend/react-starter/src/public/cart.jsx) · modificado | `readLine` y `readCart` reconocen el formato anterior y el actual. `CartProvider` agrega `addCombo` y mantiene la firma de `add` que usan `ProductCard` y `ProductDetailPage`. `addLine`, `setQuantity`, `remove` y `replace` usan `cartLineKey`. `getLines` devuelve el estado vigente aun si React tiene un render pendiente. `replace` fusiona los datos revalidados de las líneas actuales y conserva sus cantidades. |
| Actualización y presupuesto mixto | [`CartPanel.jsx`](../../Frontend/react-starter/src/public/CartPanel.jsx) · modificado | `refresh` y `fetchCartResource` consultan `getPublicProduct` o `getPublicCombo` una vez por ficha y cubren las altas durante cada tanda de solicitudes. `refreshedLine` resuelve la variante o el combo con los datos vigentes. `QuantityInput` llama a `setQuantity` cuando hay una edición. `requestQuote`, `removeLine` y `cancelRefresh` controlan las condiciones para abrir WhatsApp y la cancelación mediante `AbortController`. |
| Identidad, datos y mensaje | [`cartUtils.js`](../../Frontend/react-starter/src/public/cartUtils.js) · modificado | `cartResourceKey` deduplica fichas y `cartLineKey` distingue variantes. `validQuantity` y `validComboId` comparten las reglas del formulario y de la lectura guardada. `productCartSnapshot` y `comboCartSnapshot` extraen los datos de cada línea. `cartMessage`, `quoteBlock` y `navigateToWhatsApp` construyen el texto y navegan al enlace configurado por `publicConfig.js`. Se conserva el formato utilizado por la ficha de producto. |
| Presupuesto directo | [`ComboDetailPage.jsx`](../../Frontend/react-starter/src/public/ComboDetailPage.jsx) · modificado | `ComboDetail` usa `addCombo`, los estilos públicos existentes y `getPublicCombo` para la revalidación de `requestQuote`. Distingue retiro, fallo recuperable y cancelación al desmontarse. `ComboGallery` recalcula la portada efectiva cuando cambia la galería. |
| Agregado desde Inicio | [`ComboCard.jsx`](../../Frontend/react-starter/src/public/ComboCard.jsx) y [`HomePage.jsx`](../../Frontend/react-starter/src/public/HomePage.jsx) · modificados | `HomeCombos` habilita `allowAdd`. `ComboCard.addToCart` reutiliza `getPublicCombo`, `addCombo` y los estilos del botón de las tarjetas de producto. La acción valida la publicación y toma el precio vigente antes de sumar una unidad. |
| Presentación de las tarjetas de Inicio | [`public.css`](../../Frontend/react-starter/src/public/public.css) · modificado | Los estilos de `.home-combos .combo-card` reducen el alto de la foto y el espaciado del título, el precio y el pie. La altura del botón se conserva y el estado vacío deja de reservar espacio. |

**Inventario.** Siete módulos de aplicación y dos archivos de pruebas existentes modificados. Cero clases Java, DTO, servicios, controladores o componentes React nuevos. Se reutilizan nueve tipos Java del contrato público de detalle.

| Tipos reutilizados | Cantidad | Propósito |
| --- | ---: | --- |
| `PublicComboController`, `PublicProductController` | 2 | Atender `GET /api/public/combos/{id}` y `GET /api/public/products/{id}`. |
| `PublicComboService`, `PublicProductService` | 2 | Resolver fichas publicadas y los datos actuales de combos, productos y variantes. |
| `PublicComboDetailResponse`, `ComboImageResponse`, `PublicProductDetailResponse`, `PublicProductVariantResponse`, `ProductImageResponse` | 5 | Proveer los nombres, precios, imágenes y datos de las variantes que se usan en el carrito. |

Los GET de detalle permanecen públicos en `SecurityConfig`. Las condiciones de publicación, los permisos y los filtros se verificaron en el código existente y se apoyan en las pruebas HTTP y MySQL de la tanda 3. [Informe de la tanda 3](resultado-tanda-3-combos.md)

**Responsabilidad única.** `CartProvider` controla identidad, cantidades y persistencia. `CartPanel` coordina las consultas y `cartMessage` transforma líneas vigentes en texto. Por ejemplo, `replace` aplica los datos de una ficha sin decidir cómo se redacta el presupuesto.

## Volumen del cambio

Recuento con `git diff --numstat` sobre `6a90248`. Se excluyen este informe nuevo y el renglón de resultado en el plan.

| Grupo | Archivos nuevos | Archivos modificados | Líneas agregadas | Líneas eliminadas |
| --- | ---: | ---: | ---: | ---: |
| Aplicación | 0 | 7 | 309 | 90 |
| Pruebas | 0 | 2 | 310 | 2 |
| Documentación fuera del resultado | 0 | 0 | 0 | 0 |
| **Total** | **0** | **9** | **619** | **92** |

## Tests ejecutados y resultados

| Categoría | Comando o conjunto | Evidencia y resultado |
| --- | --- | --- |
| Línea base | `npm.cmd test -- src/public/cartUtils.test.js src/public/PublicPages.test.jsx src/public/publicService.test.js` | **57 pruebas exitosas** antes del cambio. |
| Verificación dirigida | Mismo comando después de implementar el flujo inicial | **70 pruebas exitosas** en los tres archivos. |
| Agregado desde Inicio | `npm.cmd test -- src/public/PublicPages.test.jsx -t Inicio` | **5 pruebas exitosas**, incluidas 3 nuevas. Verifican el agregado con datos vigentes, la acumulación y los avisos de error `404` y `503`. |
| Espaciado de las tarjetas | Medición en el navegador local del comentario | **PASS**. La tarjeta pasó de 479 a 382 px de alto. El bloque de información pasó de 137 a 92 px y el pie pasó de 75 a 48 px. El botón conservó sus 38 px de alto. |
| Unitarios | [`cartUtils.test.js`](../../Frontend/react-starter/src/public/cartUtils.test.js) | **1 caso nuevo exitoso**. Verifica el mensaje mixto exacto, singular y plural de combos y exclusión de datos internos. Los casos existentes validan el formato de variantes. |
| Integración de React | [`PublicPages.test.jsx`](../../Frontend/react-starter/src/public/PublicPages.test.jsx) | **12 casos nuevos exitosos**. Cubren persistencia y recarga, IDs iguales, acumulación y límites, cambios de precio y SKU, deduplicación por producto, retirada representada por `404`, red y reintento. Validan el texto y el enlace de ambos recorridos con una ventana simulada. |
| Concurrencia | Casos de respuestas demoradas dentro de `PublicPages.test.jsx` | **PASS**. Verifican alta, baja y cantidad durante el presupuesto y la cancelación al salir de la ficha, cerrar el panel o quitar la última línea. |
| Regresión de frontend | `npm.cmd test` | **475 pruebas exitosas en 48 archivos**, incluidos los 16 casos nuevos. |
| Análisis estático y build | `npm.cmd run lint` y `npm.cmd run build` | **PASS** en ambas verificaciones. Vite generó el artefacto en `dist`. |

### Tests fallidos e incidentes

Las verificaciones ejecutadas cerraron con **0 tests fallidos** y **0 incidentes técnicos registrados**.

### Tests faltantes y riesgos residuales

Las pruebas previstas para la tanda 6 se implementaron y ejecutaron. El siguiente cuadro indica las comprobaciones del entorno que quedan pendientes.

| Comportamiento pendiente | Motivo | Riesgo e impacto potencial | Verificación prevista |
| --- | --- | --- | --- |
| Apertura de WhatsApp y alternativa de navegación en la misma pestaña con bloqueo de ventanas | Las pruebas de la tanda ejecutan React en jsdom con `window.open` simulado. | Las políticas del navegador o del dispositivo pueden impedir la transición a WhatsApp, aunque la URL y su texto sean correctos. | Verificar ambos recorridos y la navegación alternativa en un navegador real durante la tanda 7. |
| Retiro de combos y revalidación del carrito contra la API y el entorno de destino | Las integraciones del frontend simularon el `404` y los fallos transitorios. La tanda 3 probó el contrato HTTP y la persistencia. | Diferencias de versión o configuración podrían dejar desalineadas la publicación, la disponibilidad en la ficha y la revalidación del carrito. | Publicar, editar, pausar y retirar una promoción en el recorrido integral de la tanda 7 con Spring Boot, MySQL y el entorno de destino. |

## Decisiones pendientes descubiertas

Ninguna decisión pendiente. Se incorporó la decisión acordada de incluir las altas concurrentes tras revalidarlas.

## Archivos modificados

- Aplicación · `CartPanel.jsx`, `ComboCard.jsx`, `ComboDetailPage.jsx`, `HomePage.jsx`, `cart.jsx`, `cartUtils.js` y `public.css` en `Frontend/react-starter/src/public`.
- Pruebas · `PublicPages.test.jsx` y `cartUtils.test.js` en `Frontend/react-starter/src/public`.
- Documentación · Actualización del renglón de la tanda 6 en `plan-implementacion-combos.md` y creación de este informe.

## Checklist de cierre

- [x] El carrito conserva las líneas anteriores y distingue productos, variantes y combos.
- [x] Las tarjetas de Inicio agregan una unidad del combo vigente por clic.
- [x] Las dos consultas usan datos vigentes y cantidades correctas. Cada combo ocupa una sola línea de pedido.
- [x] El retiro bloquea la consulta, el error transitorio permite reintentar y las ediciones durante la actualización se conservan.
- [x] Pasaron las pruebas dirigidas, la regresión completa de frontend, lint y build.
- [x] El registro técnico y el volumen se contrastaron con el diff de la tanda.
- [ ] Recorrido de navegador con la API y el entorno de destino, asignado a la tanda 7.

**Primera revisión humana.** Revisar `CartPanel.refresh` junto con `CartProvider.replace` y el caso de respuestas demoradas. Ahí se decide qué líneas vigentes se incluyen en el enlace cuando cambia el pedido durante la verificación.
