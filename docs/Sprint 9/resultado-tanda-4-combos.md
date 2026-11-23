# Sprint 9 · Resultado de la Tanda 4 de Combos

**Estado** · **COMPLETA** el 23 de noviembre de 2026 según el [criterio de cierre de la Tanda 4](plan-implementacion-combos.md#tanda-4--gestión-de-combos-en-el-panel).

## Cambios realizados

- **Combos** aparece después de **Ofertas** en el panel. **SUPER_ADMIN**, **ADMIN** y **USER** pueden usar el listado de 20 fichas por página y acceder a sus estados **Borrador**, **Publicado** y **Pausado**.
- El alta abre la galería del borrador guardado. El formulario valida nombre, descripción, precio positivo en ARS y de uno a cinco SKU ordenados. Una edición rechazada conserva lo escrito.
- La galería admite hasta cinco fotos. Se pueden subir, reordenar, borrar y elegir como portada. Según la decisión confirmada, subir una foto al primer lugar también la convierte en portada. Si se guarda el orden y falla el cambio de portada, el operador debe consultar la galería antes de otro envío.
- El panel publica, pausa, reactiva y pide confirmar el borrado identificando el combo por nombre. Un fallo de red o servidor permite consultar el estado antes de un nuevo intento. En una edición incierta, la ficha vigente se muestra junto al formulario que conserva los cambios.

## Diferencias respecto del plan

El gestor previsto se implementó como el adaptador **ComboImageManager** y el componente compartido **ImageGalleryManager**. La extracción hizo necesario modificar **ProductImageManager**, que conserva su interfaz y usa el mismo componente con las operaciones de Productos. Se verificó la galería de ambos flujos. La elección de cambiar la portada al subir una foto al primer lugar se resolvió antes de implementar.

## Registro técnico de cambios

Las rutas del frontend en la tabla son relativas a **Frontend/react-starter/src**.

| Cambio | Ruta y símbolos | Responsabilidad y dependencias |
| --- | --- | --- |
| Agregado | **catalog/combos/pages/ComboManagementPage.jsx** · **ComboManagementPage**, **save**, **changePublication**, **remove**, **reviewMutation** | Coordina la paginación y las mutaciones mediante **comboService**. Usa el ID de alta para abrir la galería y activa el diálogo de borrado por ficha. Para resolver una respuesta incierta consulta el listado si fue un alta o la ficha por ID en los demás casos. |
| Agregado | **catalog/combos/components/ComboForm.jsx** · **ComboForm**, **validate**, **submit** | Mantiene los valores ingresados y prepara el cuerpo de alta o edición. Reutiliza **FormField** y **fieldErrors**. La página conserva el componente montado durante errores y consultas de revisión. |
| Agregados | **catalog/combos/components/ComboImageManager.jsx** · **ComboImageManager**. **catalog/components/ImageGalleryManager.jsx** · **ImageGalleryManager**, **move**, **review**, **mutate** | El adaptador inyecta las cinco operaciones de **comboService**. El gestor común controla el diálogo, la carga, el orden, la portada, el borrado y la revisión de resultados inciertos. Usa **RequestError** para los mensajes de API. |
| Modificado | **catalog/products/components/ProductImageManager.jsx** · **ProductImageManager** | Conserva las propiedades del gestor de Productos y conecta la galería compartida con su servicio existente. Las operaciones se resuelven al invocarlas. |
| Agregado y modificado | **catalog/combos/services/comboService.js** y **services/endpoints.js** · **listCombos**, **getCombo**, **createCombo**, **updateCombo**, **setComboPublication**, **deleteCombo** y las cinco operaciones de fotos | Traducen las acciones de la interfaz a **/api/catalog/combos**, sus rutas por ficha y sus subrutas de publicación e imágenes. Usan **apiClient**, **{ publicado }** para la transición, **{ imageIds }** para el orden y multipart con campo **file** para la carga. Deshabilitan el reenvío automático de mutaciones. |
| Modificados | **app/AppRouter.jsx**, **app/AppLayout.jsx** · **AppRouter**, **AppLayout** | Registran **/app/catalog/combos** y usan **ProtectedRoute** con los tres roles admitidos. El enlace sigue la misma regla. Spring conserva la autorización y validación de la API mediante **SecurityConfig**, los controladores y **GlobalExceptionHandler**. |

**Inventario de producción** · **5 módulos nuevos** (4 componentes React y 1 servicio JavaScript), **4 módulos modificados** y **16 piezas reutilizadas sin cambios** en el inventario acordado.

- **6 módulos de frontend** · **ProtectedRoute**, **apiClient**, **RequestError**, **FormField**, **fieldErrors** y **formatPrice**.
- **2 controladores Java** · **ComboController** y **ComboImageController**.
- **2 servicios Java** · **ComboService** y **ComboImageService**.
- **6 DTO Java** · **ComboWriteRequest**, **ComboResponse**, **ComboPageResponse**, **ComboPublicationRequest**, **ComboImageResponse** y **ComboImageOrderRequest**.
- **0 clases Java nuevas o modificadas**. El diff tampoco incluye migraciones ni configuración.

**Diseño** · Responsabilidad única en **ComboForm**, que valida y prepara los datos, y **comboService**, que implementa el contrato HTTP. Inversión de dependencias en **ImageGalleryManager**, que recibe **list**, **upload**, **setPrimary**, **reorder** y **remove** de cada adaptador. Así, el diálogo común puede operar con ambos recursos sin importar sus servicios.

## Volumen del cambio

El conteo incluye archivos nuevos y excluye este informe y los cambios previos de las Tandas 1 a 3.

| Grupo | Líneas agregadas | Líneas eliminadas |
| --- | ---: | ---: |
| Código de aplicación, incluida la extracción de galería | 553 | 151 |
| Pruebas | 343 | 0 |
| Documentación, actualización del plan | 1 | 1 |
| Configuración y migraciones | 0 | 0 |
| **Total** | **897** | **152** |

## Tests ejecutados y resultados

| Categoría | Verificación | Resultado |
| --- | --- | --- |
| Integración React con API simulada | **ComboManagementPage.test.jsx** · alta y galería, validación, conservación de la edición, carga fallida y reintento, orden y portada, conflictos, estados de publicación, revisión antes de repetir y borrado cancelado o confirmado | **PASS · 9 casos** |
| Contrato del cliente HTTP | **comboService.test.js** · rutas, paginación, señales de cancelación, verbos, JSON, multipart y opciones contra reenvíos automáticos | **PASS · 3 casos** |
| Acceso y navegación | **AppRouter.products.test.jsx** · enlace después de Ofertas y acceso por cada uno de los tres roles. Acceso directo anónimo y rol no habilitado sin peticiones de combos | **PASS · 5 casos nuevos** |
| Regresión de galería de Productos | **ProductImageManager.test.jsx** · carga, límite de cinco, orden y portada, borrado, revisión ante fallo y cierre | **PASS · 7 casos** |
| Regresión completa del frontend | **npm.cmd test** · la suite incluye las filas anteriores y los recorridos existentes de Productos, Ofertas, navegación y cliente HTTP | **PASS · 445 casos en 48 archivos** |
| Análisis estático y compilación | **npm.cmd run lint** y **npm.cmd run build** | **PASS** |

### Tests fallidos durante la ejecución

La primera regresión dirigida dejó una suite de Productos sin ejecutar por un fallo de importación. La corrida dirigida posterior ejecutó 67 casos y registró dos fallos de prueba. La primera ejecución de lint detectó una importación sin uso. La verificación final pasó completa.

### Tests faltantes

Se implementaron y ejecutaron las pruebas React de recorrido y acceso que exige la Tanda 4. La interacción en navegador con Spring, MySQL y el almacenamiento de imágenes está prevista para la **Tanda 7**. Las simulaciones no demuestran la carga multipart a través del proxy, la sesión real con cookies y CSRF ni la entrega de imágenes por CloudFront. El recorrido integral debe comprobar esos puntos con los tres roles y verificar la imagen resultante después de la carga.

## Incidentes

### INC-COMBO-15 · Regresión de importación en Productos

- **Contexto y prueba afectada** · Primera ejecución dirigida de **ProductManagementPage.test.jsx** tras extraer la galería.
- **Esperado** · La página de Productos se importa y sus pruebas corren con el mock parcial existente.
- **Obtenido** · Vitest abortó la suite al importar el adaptador por una referencia a **uploadProductImage** ausente en el mock. Los 7 casos de la prueba de galería pasaron.
- **Clasificación y causa** · Defecto de implementación. El adaptador resolvía todas las operaciones al cargar el módulo. El diseño previo las resolvía al usarlas.
- **Resolución** · Mantener la resolución bajo demanda en **ProductImageManager**. **Código productivo modificado** · Sí. **Tests modificados** · No. **Configuración o migraciones modificadas** · No.
- **Resultado posterior y aprendizaje** · **PASS**. La prueba de página y la galería pasaron en la suite completa. Preservar el momento de resolución de dependencias cuando se extrae un componente.

### INC-COMBO-16 · Dos aserciones de las pruebas nuevas

- **Contexto y prueba afectada** · Primera corrida dirigida de **ComboManagementPage.test.jsx**.
- **Esperado** · Comprobar el segundo envío del archivo tras la revisión y verificar el límite de decimales.
- **Obtenido** · El caso de carga usó un nombre inválido de matcher. El caso de decimales buscó por nombre accesible exacto después de que el mensaje de error se incorporó a la etiqueta del campo.
- **Clasificación y causa** · Defectos de las pruebas. Las causas quedaron confirmadas en el mensaje de Vitest y en el DOM que mostró Testing Library.
- **Resolución** · Usar **toHaveBeenNthCalledWith** y retener la referencia al campo antes de cambiar la validación. La prueba verifica también que un valor válido limpia el indicador de error. **Código productivo modificado para resolver el incidente** · No. **Tests modificados** · Sí. **Configuración o migraciones modificadas** · No.
- **Resultado posterior y aprendizaje** · **PASS**. Las aserciones verifican las llamadas y la transición de validación del campo.

### INC-COMBO-17 · Importación sin uso en las pruebas

- **Contexto y prueba afectada** · Primera ejecución de **npm.cmd run lint**.
- **Esperado** · Análisis estático sin errores.
- **Obtenido** · ESLint informó **no-unused-vars** por una importación de **waitFor** en la prueba nueva de la página.
- **Clasificación y causa** · Defecto de la prueba. El archivo conservaba una importación sin referencias.
- **Resolución** · Quitar la importación. **Código productivo modificado** · No. **Tests modificados** · Sí. **Configuración o migraciones modificadas** · No.
- **Resultado posterior y aprendizaje** · **PASS**. Lint se ejecutó de nuevo sobre todo el frontend.

## Riesgos residuales

- Un alta puede haberse guardado aunque se pierda la respuesta. El panel consulta la primera página y preserva lo escrito para que el operador pueda revisar si ya existe un borrador. El contrato actual permite altas idénticas, de modo que un segundo envío manual todavía puede crear un duplicado.
- Ordenar y cambiar portada son dos operaciones independientes. Si solo se aplica la primera, la galería puede quedar con un orden nuevo y la portada anterior hasta que el operador consulte la galería y elija la portada.

## Decisiones pendientes descubiertas

Ninguna. Se aplicó la decisión confirmada sobre la portada y se mantuvieron los contratos y permisos acordados.

## Archivos modificados

- **Frontend, producción** · Los nueve módulos de la tabla de registro técnico.
- **Frontend, pruebas** · Nuevos **catalog/combos/pages/ComboManagementPage.test.jsx** y **catalog/combos/services/comboService.test.js**. Modificado **app/AppRouter.products.test.jsx**, con rutas relativas a **Frontend/react-starter/src**.
- **Sprint 9** · Nuevo **resultado-tanda-4-combos.md**. Actualizado el resultado de ejecución de la Tanda 4 en [plan-implementacion-combos.md](plan-implementacion-combos.md#tanda-4--gestión-de-combos-en-el-panel).

## Cierre

- [x] Listado, alta, edición y galería disponibles desde el panel.
- [x] Publicación, pausa, reactivación y borrado confirmado cubiertos por pruebas React.
- [x] Manejo de rechazos y resultados inciertos cubierto por pruebas React.
- [x] Acceso por los tres roles y redirección sin sesión verificados.
- [x] Regresión del frontend, lint y build completos.
- [ ] Recorrido en navegador con backend real, programado para la Tanda 7.

Para la revisión humana, priorizar **ImageGalleryManager.move**, que coordina el orden y la portada, y **ComboManagementPage.reviewMutation**, que decide qué consultar después de una respuesta incierta.
