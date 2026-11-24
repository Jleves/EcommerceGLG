# Sprint 9 — Plan de implementación de Combos

**Estado del plan:** diseño acordado. Las siete tandas están pendientes de ejecución.

El personal del corralón crea cada combo desde cero, le asigna un precio único y lo publica como una promoción independiente. El comprador puede pedir presupuesto por WhatsApp desde la ficha o agregar el combo al mismo carrito que los productos. Al terminar la campaña, el personal puede pausarla para reutilizarla en otra temporada o eliminarla definitivamente.

Este documento sigue la [plantilla de planificación por tandas](../../PROMPT_GENERAR_PLAN_IMPLEMENTACION.md). Las decisiones de producto previas se pueden consultar en el [modelo inicial](../modelo-inicial.md).

## 1. Diseño acordado

| Tema | Decisión para Sprint 9 |
| --- | --- |
| Composición | Nombre y descripción obligatorios. En la descripción, el personal indica los artículos y cantidades que incluye **un combo**. Puede combinar artículos que ya vende el corralón con otros que nunca se cargaron en el catálogo. |
| Precio | Un precio orientativo en pesos argentinos por el combo entero. El personal puede editarlo. Dos combos cuestan dos veces ese importe. Los precios de los productos y variantes del catálogo son independientes. |
| SKU | Entre uno y cinco códigos manuales, en orden de carga y de uso exclusivo del panel de administración. Un código puede coincidir con el de una variante y reutilizarse en distintos combos. Dentro del mismo combo se rechazan duplicados, incluyendo diferencias de mayúsculas o espacios exteriores. |
| Imágenes | Galería propia de hasta cinco fotos. Para publicar se necesita al menos una foto publicada. La primera es portada por defecto. El personal puede elegir otra y reordenar la galería. |
| Publicación | El alta crea un borrador oculto. Publicar o reactivar lleva el combo al principio del listado. Editar el precio, la descripción, los códigos o las fotos conserva su posición. La vigencia se controla manualmente. |
| Fin de la campaña | Pausar oculta la ficha y conserva sus datos y fotos. Eliminar requiere confirmación, retira la ficha y programa la limpieza de sus objetos en S3. |
| Inicio y navegación | Bloque debajo de Ofertas y antes de Categorías, con hasta seis combos y acceso a todos. Página `/combos`, ficha compartible `/combos/:id` y enlace después de Ofertas en el menú de escritorio y móvil. Sin promociones publicadas, se oculta el bloque del inicio. El menú permanece y la página explica que por el momento no hay combos. |
| Catálogo y métricas | Los combos tienen su propia sección. Quedan fuera de categorías, características, filtros, buscador de productos y rankings de productos. Las métricas específicas de combos se postergan para otro sprint. |
| Presupuesto | WhatsApp directo desde la ficha y carrito mixto con productos y otros combos. Cada renglón de combo incluye su nombre y la cantidad pedida. El precio orientativo y la descripción se muestran en la web. Antes de abrir WhatsApp se usan los datos vigentes, sin reconfirmación por cambios de precio o composición. |
| Permisos | `SUPER_ADMIN`, `ADMIN` y `USER` pueden crear, editar, gestionar fotos, publicar, pausar y eliminar. El visitante anónimo puede consultar los publicados y pedir presupuesto desde la ficha o el carrito. |

### Por qué se eligió la carga independiente

Vincular hasta cinco variantes sería viable sin traer sus categorías ni características. La dificultad estaría en definir qué ocurre con la campaña cuando se agota una variante, cambia su presentación o se elimina su foto. Copiar datos al crear el combo también sería posible, pero implicaría elegir variantes y definir cómo se copian las imágenes. Para esta versión se acordó un único formulario manual, incluso para los combos que mezclan artículos existentes y nuevos.

El personal no tiene que comprobar si un artículo ya existe ni desvincular productos al eliminar la promoción. Cada foto pertenece al combo. Aunque se use el mismo archivo de origen para ilustrar un producto y un combo, las cargas tendrán claves S3 independientes.

La contrapartida es operativa. Si cambia el filtro incluido en una promoción, el personal debe revisar descripción, códigos y fotos. La aplicación puede validar los SKU duplicados dentro del combo. Con una descripción libre no puede comprobar el stock ni la correspondencia entre cada artículo y cada código. Por ejemplo, “dos mangueras iguales” se expresa en la descripción y su SKU se carga una vez. La cantidad que elige el comprador representa combos completos.

## 2. Estado actual y flujo objetivo

### Comprobado en el código actual

- **Ofertas.** Cada oferta está asociada a una variante. `PublicOfferController.list` delega en `PublicOfferService.list`, que consulta `OfferRepository.findPublicProductPage` y arma la respuesta con `PublicProductService.offersPage`. La promoción de un conjunto con precio propio necesita otra identidad.
- **SKU.** El código actual pertenece a `product_variants`, es opcional y su valor normalizado es único entre variantes. Los códigos manuales de los combos necesitan unicidad dentro de cada combo.
- **Imágenes.** `ProductImageService.upload` usa `ImageProcessor.validateAndGenerate`, reserva un lugar y llama a `S3ImageStorage.put` para miniatura y detalle WebP. La base conserva claves y `ProductImageUrlService.toCloudFrontUrl` construye las URLs. `ImageStorageCleanupJob.run` procesa operaciones de productos. Guardar en el combo una URL del producto haría depender su foto de la limpieza del catálogo.
- **Inicio y carrito.** `HomePage` pide seis ofertas y después muestra Categorías. `CartProvider` guarda líneas por producto y variante en `glg-public-cart-v1`. `CartPanel.refresh` vuelve a consultar los artículos al abrir el carrito y antes del presupuesto. `cartMessage` prepara el texto para WhatsApp. El combo 15 y el producto 15 deberán poder coexistir.
- **Seguridad y métricas.** La gestión de ofertas ya admite los tres roles pedidos. `SecurityConfig` enumera los GET públicos permitidos. La captura actual de vistas distingue productos y categorías. El modelo inicial contempla métricas de presupuesto, pero esa previsión por sí sola no acredita su implementación. El nuevo detalle debe evitar emitir vistas de producto con IDs de combo.

```mermaid
sequenceDiagram
    participant H as HomePage
    participant F as publicService
    participant C as PublicOfferController
    participant S as PublicOfferService
    participant R as OfferRepository
    participant P as PublicProductService
    H->>F: getPublicOffers(0, 6)
    F->>C: GET /api/public/offers
    C->>S: list(page, size)
    S->>R: findPublicProductPage(pageable)
    R-->>S: Página de productos con ofertas
    S->>P: offersPage(página, page, size)
    P-->>S: Página pública
    S-->>C: Resultado paginado
    C-->>F: 200 con tarjetas
    F-->>H: Ofertas para el inicio
```

### Comportamiento propuesto

Los nombres de clases, métodos y contratos específicos de combos son **propuestos**. El recorrido completo une administración, exhibición y presupuesto.

```mermaid
sequenceDiagram
    actor A as Personal
    participant G as ComboManagementPage
    participant C as ComboController
    participant S as ComboService
    participant I as ComboImageService
    participant DB as MySQL
    participant O as S3ImageStorage
    actor U as Comprador
    participant F as ComboDetailPage
    participant Q as PublicComboController
    A->>G: Guardar nombre, descripción, precio y códigos
    G->>C: create(datos)
    C->>S: create(datos)
    S->>DB: Guardar borrador y códigos
    DB-->>G: Ficha con ID a través de la API
    G->>I: upload(comboId, archivo) mediante el controlador de fotos
    I->>O: put(miniatura) y put(detalle)
    I->>DB: Publicar la foto reservada y registrar portada
    G->>C: setPublication(id, publicado)
    C->>S: setPublication(id, publicado)
    S->>DB: Verificar ficha y portada, actualizar publicación
    U->>F: Abrir desde inicio, listado o enlace
    F->>Q: get(id)
    Q-->>F: Precio, composición y galería
    U->>F: Pedir presupuesto del combo
    F->>Q: get(id) para revalidar
    alt Sigue publicado
        F-->>U: Abrir WhatsApp con nombre vigente y cantidad
    else Fue pausado o eliminado
        F-->>U: Informar que ya no está publicado
    end
```

## 3. Contratos técnicos propuestos

**Persistencia.** Crear `combos`, `combo_skus`, `combo_images` y `combo_image_storage_operations`. Los códigos y las fotos pertenecen al combo. Las operaciones conservan las claves necesarias para limpiar S3 incluso después de eliminar la ficha. El esquema prescinde de claves foráneas a productos, variantes, categorías y características.

**Valores técnicos.** Nombre y SKU de hasta 160 caracteres, descripción de hasta 1.000 y precio positivo `DECIMAL(15,2)`. Conservar el SKU de exhibición y una forma normalizada para la restricción única por combo. Estados internos `DRAFT`, `PUBLISHED` y `PAUSED`, con las etiquetas **Borrador**, **Publicado** y **Pausado**. Orden público por última publicación descendente e ID descendente como desempate. Repetir la solicitud de publicar un combo ya publicado conserva su posición.

| Interfaz propuesta | Comportamiento |
| --- | --- |
| `/api/catalog/combos` y `/api/catalog/combos/{id}` | Listado administrativo paginado, detalle, alta, edición y eliminación. El alta recibe nombre, descripción, precio y SKU y devuelve el borrador con su ID. |
| `PUT /api/catalog/combos/{id}/publication` | Publicar, reactivar o pausar. El servidor comprueba los requisitos de publicación. |
| `/api/catalog/combos/{id}/images` | Listar y subir fotos. Usar `DELETE /{imageId}`, `PUT /{imageId}/primary` y `PUT /order` bajo esta ruta, siguiendo el contrato de productos. Las cargas pasan por el backend. |
| `GET /api/public/combos` | Página de publicados con ID, nombre, precio y portada. Inicio pide seis. El listado pide veinte por página. Las tarjetas no necesitan traer la galería ni los SKU. |
| `GET /api/public/combos/{id}` | Ficha con ID, nombre, descripción, precio y galería. Los SKU se consultan mediante la API administrativa. Borrador, pausado, eliminado o ID inexistente devuelven `404` al comprador. |
| Carrito del navegador | Identidad explícita por tipo. Producto conserva `productId` y `variantId`. Combo usa `comboId`. Las líneas antiguas sin tipo se leen como productos y conservan sus cantidades. |

**Errores.** Datos inválidos devuelven `400`. Conflictos con el estado vigente devuelven `409`, por ejemplo publicar sin foto, intentar una sexta carga o quitar la única foto de un combo publicado. Para cambiar esa única foto se puede subir otra primero o pausar la promoción. Tras un fallo de almacenamiento, el panel permite revisar el resultado y reintentar. Las fotos pendientes quedan fuera de las respuestas públicas.

## 4. Orden de implementación

| Tanda | Objetivo | Depende de | Estado |
| --- | --- | --- | --- |
| 1 | Entidad, SKU y administración de borradores | Diseño acordado | Planificada |
| 2 | Galería propia y limpieza de S3 | 1 | Planificada |
| 3 | Publicación, pausa, eliminación y lectura pública | 1 y 2 | Planificada |
| 4 | Gestión en el panel | 3 | Planificada |
| 5 | Inicio, navegación, listado y ficha pública | 3 | Planificada |
| 6 | Carrito mixto y WhatsApp | 3 y 5 | Planificada |
| 7 | Validación integral y registro de evidencia | 4 y 6 | Planificada |

```text
1 → 2 → 3 ─┬→ 4 ─────────┐
           └→ 5 → 6 ─────┴→ 7
```

En los mapas de código, `BE` representa `Backend/spring-starter/src/main/java/com/ashenox/starter`, `FE` representa `Frontend/react-starter/src` y `SQL` representa `Backend/spring-starter/src/main/resources/db/migration`. La última migración inspeccionada es V16. Verificar la siguiente versión libre al comenzar cada tanda.

## Tanda 1 — Entidad y administración de borradores

**Objetivo.** Guardar una ficha manual, consultarla y editarla desde la API autenticada. **Depende de:** diseño acordado.

**Mapa de código y archivos previstos**

- **Nuevo:** `BE/catalog/combo/controller/ComboController` expone `create`, `update`, `get` y `list`. `BE/catalog/combo/service/ComboService` valida la ficha y sus códigos. `BE/catalog/combo/repository/ComboRepository` lee y persiste el conjunto.
- **Nuevos:** modelo de `Combo`, códigos ordenados y DTO de escritura, detalle y página dentro de `BE/catalog/combo`. Migración en `SQL` con fichas, códigos, restricciones e índice para el orden de publicación.
- **Modificado:** `BE/security/config/SecurityConfig` incorpora las rutas administrativas para los tres roles.

```mermaid
sequenceDiagram
    participant C as ComboController
    participant S as ComboService
    participant R as ComboRepository
    participant DB as MySQL
    C->>S: create(nombre, descripción, precio, SKU)
    S->>S: Validar ficha y normalizar códigos
    S->>R: save(borrador y códigos ordenados)
    R->>DB: Guardar en una transacción
    DB-->>R: Ficha persistida
    R-->>S: Combo con ID
    S-->>C: Detalle administrativo
```

**Pruebas.** Cubrir uno y cinco SKU, rechazo de cero y seis, duplicados normalizados, precio inválido, edición fallida sin pérdida de códigos y reutilización entre combos y con una variante. Verificar la migración en MySQL, el acceso con cada rol y el rechazo del anónimo.

**Criterio de cierre.** Alta y edición son atómicas y la API devuelve los datos persistidos. Quedan por probar las imágenes y la visibilidad pública en las tandas 2 y 3.

**Commit sugerido:** `combos: agregar fichas independientes y codigos de referencia`, con modelo, migración, API, seguridad y sus pruebas.

**Resultado de ejecución** · **COMPLETA** el 23 de noviembre de 2026. API administrativa y migración V17 verificadas en H2 y MySQL 8.4. La regresión completa ejecutó 735 casos y encontró tres expectativas de prueba incorrectas. Las tres clases afectadas pasaron sus 11 casos en la repetición dirigida y se verificó el JAR. El cierre de Surefire en la corrida completa queda registrado como incidente de entorno. [Informe de la tanda 1](resultado-tanda-1-combos.md)

## Tanda 2 — Galería propia en S3

**Objetivo.** Gestionar fotos del combo, mantener una portada y recuperar cargas parciales. **Depende de:** tanda 1.

**Mapa de código y archivos previstos**

- **Nuevos en `BE/catalog/combo/image`:** `ComboImageController` y `ComboImageService` para `list`, `upload`, `setPrimary`, `reorder` y `delete`. Agregar modelos, repositorios y `ComboImageCleanupJob.run` para procesar operaciones pendientes.
- **Existentes a reutilizar:** `ImageProcessor.validateAndGenerate`, `S3ImageStorage.put/delete` y `ProductImageUrlService.toCloudFrontUrl`. Conservar el comportamiento de validación, transformación y entrega de imágenes de productos.
- **Nueva migración en `SQL`:** galería y operaciones recuperables. Las claves de ambas versiones usan `combos/{comboId}/images/{imageId}/{revision}/`, con `thumb.webp` y `detail.webp`.

```mermaid
sequenceDiagram
    participant C as ComboImageController
    participant S as ComboImageService
    participant P as ImageProcessor
    participant DB as MySQL
    participant O as S3ImageStorage
    C->>S: upload(comboId, archivo)
    S->>P: validateAndGenerate(archivo)
    S->>DB: Reservar cupo y persistir intención y claves
    S->>O: put(miniatura) y put(detalle)
    alt Ambas escrituras completadas
        S->>DB: Publicar foto y asignar portada si es la primera
        S-->>C: Foto y URLs de CloudFront
    else Fallo o interrupción
        S->>DB: Mantener operación recuperable para limpieza
    end
```

**Concurrencia y recuperación.** Serializar los cambios de galería por combo. Contar las cargas pendientes para el límite de cinco. Mantener una sola portada y promover la siguiente foto al quitarla. Persistir la intención de limpieza antes de perder las claves. Un reinicio o un fallo al borrar uno de los dos objetos debe permitir reintentar el trabajo. Una carga tardía no puede volver a publicar una foto eliminada ni dejar objetos fuera de seguimiento.

**Pruebas.** Archivos válidos e inválidos, competencia por el quinto cupo, cambios de portada simultáneos, orden con IDs repetidos o ajenos, fallo en la segunda escritura, reinicio y reintento del borrado. Verificar que la limpieza solo opere sobre claves del combo.

**Criterio de cierre.** Límites, portada única y recuperación demostrados con MySQL y fallos de almacenamiento reproducibles. La entrega real por CloudFront se verifica en la tanda 7.

**Commit sugerido:** `combos: gestionar galeria propia y limpieza de imagenes`, con persistencia de galería y operaciones, integración de almacenamiento y pruebas.

**Resultado de ejecución** · **COMPLETA** el 23 de noviembre de 2026. Galería administrativa y V18 verificadas con MySQL 8.4 y fallos de almacenamiento simulados. Pasaron 749 casos de regresión y 2 casos adicionales de galería de productos en MySQL. El cierre forzado de la JVM de pruebas quedó registrado y se verificó el JAR. [Informe de la tanda 2](resultado-tanda-2-combos.md)

## Tanda 3 — Publicación, eliminación y lectura pública

**Objetivo.** Publicar una ficha completa, retirarla de la API pública y conservar las operaciones necesarias para limpiar sus archivos. **Depende de:** tandas 1 y 2.

**Mapa de código y archivos previstos**

- **Modificados:** `ComboController` y `ComboService` incorporan `setPublication` y `delete`. `ComboRepository` resuelve detalle y página de publicados.
- **Nuevos:** `BE/catalog/combo/controller/PublicComboController` (`list`, `get`), `BE/catalog/combo/service/PublicComboService` y los DTO públicos de tarjeta, página y ficha.
- **Modificado:** `SecurityConfig` permite los GET públicos de listado y detalle. La gestión sigue autenticada y restringida a los tres roles.

```mermaid
sequenceDiagram
    participant A as ComboController
    participant S as ComboService
    participant DB as MySQL
    participant P as PublicComboController
    participant Q as PublicComboService
    A->>S: setPublication(id, publicado)
    S->>DB: Bloquear combo y verificar al menos una foto publicada
    S->>DB: Guardar estado y fecha de publicación
    P->>Q: get(id)
    Q->>DB: Consultar ficha publicada y galería
    DB-->>Q: Datos visibles o ausencia
    Q-->>P: Ficha pública o 404
    A->>S: delete(id)
    S->>DB: Registrar limpieza y eliminar ficha y datos dependientes
```

**Reglas.** Pausar y reactivar conserva identidad, fotos y códigos. Eliminar retira la ficha y registra la limpieza en una transacción. Una carga en curso debe terminar o seguir siendo recuperable antes de dar por concluida la limpieza. Paginar primero los combos y resolver portadas para esa página evita duplicados y consultas por tarjeta.

**Pruebas.** Borrador oculto, publicación sin portada, orden después de editar y reactivar, doble publicación, acceso anónimo, enlace a ficha pausada y eliminación con cargas pendientes o concurrentes. Crear un producto y un combo con el mismo ID numérico y un SKU coincidente para demostrar que sobreviven el producto, su precio y sus fotos.

**Criterio de cierre.** La web pública solo puede obtener campañas publicadas. El retiro se refleja en listado y detalle y deja la limpieza recuperable. La navegación real desde React queda para las tandas 4 y 5.

**Commit sugerido:** `combos: publicar pausar y retirar promociones`, con ciclo de publicación, lectura pública, eliminación y pruebas.

**Resultado de ejecución** · **COMPLETA** el 23 de noviembre de 2026. Pasaron 20 casos dirigidos de publicación y borrado, incluidos cuatro en MySQL. La repetición dirigida de regresión pasó 45 casos, la regresión MySQL de imágenes de productos pasó dos y se verificó el JAR. La corrida completa registró tres fallos. Dos casos pasaron al repetirlos y el fallo de métricas se reprodujo en el commit base. [Informe de la tanda 3](resultado-tanda-3-combos.md)

## Tanda 4 — Gestión de combos en el panel

**Objetivo.** Permitir a los tres roles preparar, publicar y retirar una campaña desde el panel. **Depende de:** tanda 3.

**Mapa de código y archivos previstos**

- **Nuevos en `FE/catalog/combos`:** `ComboManagementPage`, `ComboForm`, gestor de galería y `comboService`. Reutilizar controles de galería de productos cuando admitan operaciones inyectadas y haya cobertura para ambos usos.
- **Modificados:** `FE/app/AppRouter.jsx`, `FE/app/AppLayout.jsx` y `FE/services/endpoints.js` incorporan `/app/catalog/combos`, el acceso después de Ofertas y las llamadas administrativas.

```mermaid
sequenceDiagram
    actor U as Personal
    participant F as ComboManagementPage
    participant S as comboService
    participant A as API de combos
    U->>F: Guardar ficha y códigos
    F->>S: create(datos)
    S->>A: POST de borrador
    A-->>F: Ficha con ID
    U->>F: Cargar fotos y elegir portada
    F->>A: Subir y actualizar galería
    U->>F: Publicar
    F->>A: Cambiar publicación
    A-->>F: Ficha publicada
```

**Pruebas.** Recorrer alta, edición de códigos, carga fallida y reintento, portada, pausa y reactivación. La confirmación de borrado identifica el combo por nombre. Cancelarla conserva la ficha. Una edición rechazada debe conservar lo escrito por el operador.

**Criterio de cierre.** Pruebas React del recorrido administrativo y del acceso por rol. La integración en navegador con backend real queda para la tanda 7.

**Commit sugerido:** `combos: agregar gestion de promociones al panel`, con pantallas, servicio, navegación y pruebas de interfaz.

**Resultado de ejecución** · **COMPLETA** el 23 de noviembre de 2026. El panel administra fichas, fotos y publicación para `SUPER_ADMIN`, `ADMIN` y `USER`. Pasaron 445 pruebas de frontend, lint y build. La integración en navegador con backend real queda para la tanda 7. [Informe de la tanda 4](resultado-tanda-4-combos.md)

## Tanda 5 — Inicio, listado y ficha pública

**Objetivo.** Mostrar qué incluye cada promoción y cuánto cuesta. **Depende de:** tanda 3.

**Mapa de código y archivos previstos**

- **Modificados:** `FE/public/HomePage.jsx`, `FE/public/CategoryNavigation.jsx`, `FE/public/publicService.js` y `FE/app/AppRouter.jsx`. Incorporar `getPublicCombos(page, size)` y `getPublicCombo(id)`. En móvil, ubicar el enlace después de Ofertas en el menú desplegable.
- **Nuevos en `FE/public`:** `ComboCard.jsx` para portada, nombre y precio, `CombosPage.jsx` para listado paginado y `ComboDetailPage.jsx` para galería, composición y precio.

```mermaid
sequenceDiagram
    participant H as HomePage
    participant F as publicService
    participant A as PublicComboController
    participant D as ComboDetailPage
    H->>F: getPublicCombos(0, 6)
    F->>A: list(0, 6)
    A-->>H: Tarjetas por última publicación
    D->>F: getPublicCombo(id)
    F->>A: get(id)
    A-->>D: Composición, precio y fotos
```

**Pruebas.** Orden Ofertas → Combos → Categorías, límite de seis en inicio, paginación de veinte, navegación móvil y por teclado, y acceso mediante enlace compartido. Una respuesta vacía oculta el bloque del inicio. Un error de red debe distinguirse de esa respuesta y permitir seguir usando Ofertas y Categorías. Comprobar que el buscador no incorpore combos y que la ficha no emita eventos de vista de producto.

**Criterio de cierre.** Inicio, menú, listado y ficha representan correctamente los estados de carga, vacío, error y éxito. Las acciones de presupuesto quedan para la tanda 6.

**Commit sugerido:** `combos: mostrar promociones en inicio listado y ficha`, con navegación, vistas públicas y pruebas.

**Resultado de ejecución** · **COMPLETA** el 23 de noviembre de 2026. Inicio, menú, listado y ficha consumen la API pública de combos. Pasaron 459 pruebas de frontend, lint y build. La validación con navegador, backend real y CloudFront queda para la tanda 7. [Informe de la tanda 5](resultado-tanda-5-combos.md)

## Tanda 6 — Carrito mixto y WhatsApp

**Objetivo.** Permitir que el comprador pida dos combos de verano y tres bolsas de cemento en una sola consulta, preservando carritos anteriores. **Depende de:** tandas 3 y 5.

**Mapa de código y archivos previstos**

- **Modificado:** `FE/public/cart.jsx` lee las líneas antiguas, incorpora `addCombo` e identifica artículos por tipo al agregar, cambiar cantidad, quitar o refrescar. Se mantiene el intervalo actual de 1 a 9.999 unidades por línea.
- **Modificados:** `FE/public/CartPanel.jsx` adapta `refresh` y `requestQuote`. `FE/public/cartUtils.js` amplía `cartMessage`. `FE/public/ComboDetailPage.jsx` ofrece agregar al carrito o consultar directamente.

```mermaid
sequenceDiagram
    actor U as Comprador
    participant C as CartPanel
    participant F as publicService
    participant M as cartUtils
    participant W as WhatsApp
    U->>C: Pedir presupuesto
    C->>F: getPublicProduct y getPublicCombo según las líneas
    alt Todas siguen publicadas
        F-->>C: Datos vigentes
        C->>M: cartMessage(líneas actualizadas)
        M-->>C: Un bloque por producto o combo
        C->>W: Abrir consulta con el texto
    else Una ficha fue retirada
        C-->>U: Identificar la línea y permitir quitarla
    else Error transitorio
        C-->>U: Conservar pedido y ofrecer reintento
    end
```

**Comportamiento.** Abrir el carrito y pedir presupuesto refresca los datos. La consulta directa también revalida la ficha. Se aplican automáticamente los datos vigentes. Un `404` marca la línea retirada y bloquea el envío hasta quitarla. Un error transitorio conserva el carrito y permite reintentar. El subtotal de cada combo es su precio por la cantidad pedida. Un refresco en curso debe respetar artículos que el comprador agregue, quite o cambie de cantidad durante la consulta.

**Ejemplo del mensaje acordado**

```text
Hola, quisiera pedir un presupuesto:

Combo: Verano
Cantidad: 2 combos

Producto: Cemento
Cantidad: 3 unidades
Código: CEM-50
```

**Pruebas.** Carrito guardado con el formato anterior, producto y combo con el mismo ID, acumulación de cantidades, recarga, actualización del precio y del SKU de productos, pausa, eliminación y error de red. Comprobar el texto desde ficha y desde carrito mixto, con nombre y cantidad para combos y presentación de las variantes de producto cuando corresponda.

**Criterio de cierre.** Presupuesto con datos vigentes y cantidades correctas. Las líneas existentes se conservan y los componentes del combo no se duplican como productos. La apertura de WhatsApp solo acredita el inicio de una consulta.

**Commit sugerido:** `combos: integrar carrito mixto y presupuesto por whatsapp`, con compatibilidad de almacenamiento local y pruebas de los dos recorridos.

**Resultado de ejecución** · **COMPLETA** el 23 de noviembre de 2026. Los combos se agregan desde Inicio y desde su ficha. La ficha y el carrito mixto revalidan los artículos antes de abrir WhatsApp. Pasaron 475 pruebas del frontend, lint y build. La validación en navegador con el entorno integrado corresponde a la tanda 7. [Informe de la tanda 6](resultado-tanda-6-combos.md)

## Tanda 7 — Validación integral

**Objetivo.** Verificar el ciclo completo y dejar evidencia reproducible para Sprint 9. **Depende de:** tandas 4 y 6.

**Mapa de verificación y archivos previstos**

- **Nuevo:** `Frontend/react-starter/e2e/combos-lifecycle.mjs` para el recorrido de navegador con el patrón de integración existente. Consultar la [guía e2e del proyecto](../../Frontend/react-starter/e2e/README.md).
- **Nuevo durante la ejecución:** `docs/Sprint 9/resultado-validacion-combos.md` con entorno, versiones, comandos, resultados e incidentes. El flujo acumulado al final del plan sirve de secuencia de aceptación.

**Pruebas y entorno.** Desde el backend con Java 21, ejecutar `.\mvnw.cmd test`, `.\mvnw.cmd package` y seleccionar explícitamente las pruebas de integración optativas. Desde el frontend, ejecutar `npm test`, `npm run lint` y `npm run build`. Completar el recorrido de navegador con MySQL y Docker. En staging, usar archivos de prueba del combo para verificar escritura, entrega por CloudFront y limpieza de su prefijo. Registrar por separado los resultados locales y los del entorno de destino.

**Criterio de cierre.** Evidenciar un recorrido completo, un fallo recuperable de imágenes, la conservación del producto original y la lectura de un carrito anterior. Si falta acceso a staging o falla una prueba, registrar **PARCIAL**, el paso exacto, la causa conocida y lo que falta demostrar.

**Commit sugerido:** `combos: verificar ciclo completo de campañas y presupuesto`, con pruebas integrales y evidencia de ejecución.

**Resultado de ejecución** · **PARCIAL**. Pasaron el recorrido local en navegador, las 45 pruebas dirigidas de backend y las 475 de frontend. La regresión completa reprodujo el fallo preexistente de configuración de métricas. Staging quedó pendiente por credenciales AWS. [Informe de la tanda 7](resultado-validacion-combos.md)

## 5. Seguimiento de decisiones e incidentes

**Registro de decisiones pendientes**

| ID | Decisión | Alternativas | Tanda afectada |
| --- | --- | --- | --- |
| — | Ninguna pendiente al cerrar el diseño | — | — |

Si durante la ejecución aparece una decisión que cambie el contrato, el comportamiento, la arquitectura o los permisos, registrar `DECISIÓN PENDIENTE — DXX` con hallazgo, alternativas, consecuencias y tanda afectada. Detener esa parte según el [prompt de ejecución de tandas](../../PROMPT_EJECUTAR_TANDA.md).

**Protocolo global de incidentes.** Registrar cada defecto relevante como `INC-XXX`, indicando tanda, contexto, prueba o comportamiento, resultado esperado y obtenido. Clasificarlo como defecto de implementación o prueba, cambio deliberado de contrato, problema de entorno o datos, o causa pendiente. Distinguir causa confirmada de hipótesis. Anotar resolución, cambios en código, pruebas, configuración o migraciones, resultado posterior y riesgo residual. Conservar el plan original y actualizar cada resultado de ejecución con la evidencia y el estado `COMPLETA`, `PARCIAL` o `BLOQUEADA`.

## 6. Flujo total acumulado

**Flujo objetivo pendiente de implementación**

```text
Personal autorizado crea un borrador con nombre, descripción, precio y códigos
  → carga entre una y cinco fotos propias
  → elige portada y publica
  → la campaña aparece debajo de Ofertas, en /combos y en su ficha
  → el comprador consulta directamente o arma un carrito mixto
  → la aplicación revalida fichas y conserva las cantidades pedidas
  → WhatsApp abre la consulta con los renglones vigentes
  → el personal pausa para reutilizar o elimina definitivamente
  → la ficha retirada deja de estar disponible en la API pública
  → al eliminar, la limpieza retira los objetos propios de S3 con reintentos
```

### Orden de implementación

Primero entidad y códigos, luego galería y después publicación y retiro. A partir de ahí pueden avanzar panel y sitio público. El carrito usa la ficha pública. La validación integral reúne los recorridos de personal y comprador.

### Decisiones pendientes

Ninguna decisión funcional abierta al cerrar este plan.

### Riesgos globales

- La composición manual puede quedar desactualizada respecto de lo que ofrece el local. El personal puede editar la ficha o pausar la campaña mientras la revisa.
- MySQL y S3 pueden completar operaciones en momentos distintos. La limpieza debe conservar las claves necesarias para reintentar aun después del borrado del combo.
- CloudFront puede seguir sirviendo temporalmente una URL previamente cacheada. La retirada inmediata acordada aplica al listado y a la ficha pública.
- Un carrito persistido puede incluir una campaña de otra temporada. La revalidación antes de consultar evita presupuestar un combo retirado y conserva los demás renglones.

### Validación final

Publicar “Combo Verano”, pedir dos junto con un producto existente, cambiar el precio y comprobar el total actualizado. Pausar y comprobar el retiro del inicio, del listado y de la ficha. Reactivar y comprobar el nuevo orden. Eliminar el combo y verificar la limpieza de sus fotos. El producto original debe seguir visible con su precio y sus imágenes.

Durante la planificación se inspeccionaron código, migraciones, pruebas relacionadas y documentación. La ejecución de las tandas, las pruebas y la comprobación de S3/CloudFront corresponden a la implementación posterior.
