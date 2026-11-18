# Pruebas Postman — segundo nivel de subcategorías

Esta guía describe el contrato observado en el código. **No registra una ejecución real de Postman ni valida un despliegue.** Ejecutá las solicitudes en orden sobre una base aislada: se crean y modifican datos y no hay endpoint de borrado físico de productos. Usá nombres únicos si repetís el recorrido.

## Preparación

1. Levantá la API y su base con las migraciones aplicadas. Configurá en un entorno de Postman `baseUrl` con la dirección real, por ejemplo `http://localhost:8080` si el servidor escucha allí; no se asume que sea el puerto configurado en tu instalación.
2. Usá una cuenta existente `USER`, `ADMIN` o `SUPER_ADMIN`. Conservá habilitado el cookie jar de Postman para el mismo host. No guardes credenciales reales en la colección ni en el repositorio.
3. En todas las solicitudes JSON usá `Content-Type: application/json`. Para `POST`, `PUT` y `DELETE`, enviá además `X-XSRF-TOKEN: {{csrf}}` y las cookies del jar. Los GET administrativos requieren la cookie de acceso; los GET de `/api/public` son públicos. Si vence la sesión, autenticá nuevamente y renová CSRF.
4. Los ejemplos contienen variables numéricas sin comillas, como `{{categoria}}`: Postman las reemplaza antes de enviar; el cuerpo resultante debe ser JSON válido. Guardá manualmente el `id` de cada respuesta en la variable indicada, como texto numérico. Los IDs, timestamps, requestId y campos generados varían; los cuerpos marcados **fragmento** no son respuestas completas.

### Autenticación y CSRF

**GET** `{{baseUrl}}/api/auth/csrf` — sin body. Esperado: **204**, sin cuerpo, con cookie `XSRF-TOKEN`. Copiá su valor a `csrf` en el entorno de Postman. Asegurate de usar el valor de la cookie actual y el mismo host.

**POST** `{{baseUrl}}/api/auth/login`, con CSRF y este JSON (reemplazá los valores localmente):

```json
{"email":"<email de la cuenta>","password":"<contraseña>"}
```

Esperado: **200** con datos de usuario y cookies de sesión si la cuenta no requiere MFA. Si responde **202** con `status: MFA_REQUIRED`, el login todavía no está completo: conservá la cookie del desafío y enviá **POST** `{{baseUrl}}/api/auth/mfa/login/verify`, con CSRF y `{"code":"<código recibido>"}`. Esperado: **200** y cookies de sesión. El código es texto para conservar ceros iniciales. Comprobá la sesión con **GET** `{{baseUrl}}/api/auth/me`: **200**. Si cambia la cookie CSRF, actualizá `csrf`.

## 1. Crear categorías y jerarquía

### 1.1 Categoría principal

**POST** `{{baseUrl}}/api/catalog/categories`:

```json
{"nombre":"Prueba jerarquía principal","descripcion":"Pruebas Postman","icono":"materiales"}
```

Esperado: **201**, fragmento: `{"nombre":"Prueba jerarquía principal","activo":true}`. Guardá `id` como `categoria`.

### 1.2 Categoría auxiliar

Repetí **POST** al mismo endpoint:

```json
{"nombre":"Prueba jerarquía auxiliar","descripcion":"Destino de productos","icono":"materiales"}
```

Esperado: **201**, `activo: true`. Guardá `id` como `categoriaAux`.

### 1.3 Raíz

**POST** `{{baseUrl}}/api/catalog/subcategories`:

```json
{"categoriaId":{{categoria}},"nombre":"Raíz A","descripcion":"Primer nivel","subcategoriaPadreId":null}
```

Esperado: **201**, fragmento con `categoriaId` igual a `{{categoria}}`, `nombre: "Raíz A"` y `subcategoriaPadreId: null`. Guardá `id` como `raiz`.

### 1.4 Segunda raíz

Mismo endpoint y método:

```json
{"categoriaId":{{categoria}},"nombre":"Raíz B","descripcion":"Otra raíz","subcategoriaPadreId":null}
```

Esperado: **201** y padre `null`. Guardá `id` como `raizB`.

### 1.5 Hijo

Mismo endpoint y método:

```json
{"categoriaId":{{categoria}},"nombre":"Hijo común","descripcion":"Segundo nivel","subcategoriaPadreId":{{raiz}}}
```

Esperado: **201**, fragmento con `categoriaId` igual a `{{categoria}}`, `nombre: "Hijo común"` y `subcategoriaPadreId` igual a `{{raiz}}`. Guardá `id` como `hijo`.

### 1.6 Igual nombre bajo otro padre

Mismo endpoint y método:

```json
{"categoriaId":{{categoria}},"nombre":"Hijo común","descripcion":"Otro ámbito","subcategoriaPadreId":{{raizB}}}
```

Esperado: **201** con `subcategoriaPadreId` igual a `{{raizB}}`. Guardá `id` como `hijoB`. Se permite porque no son hermanos.

## 2. Consultas, edición y validaciones de jerarquía

En los errores, comprobá al menos HTTP y `code`; los mensajes citados corresponden al código actual. El objeto puede incluir `timestamp`, `status`, `message`, `path`, `requestId` y, en validaciones, `fieldErrors`. Ejemplo **parcial** de conflicto:

```json
{"status":409,"code":"RESOURCE_CONFLICT","message":"El padre debe pertenecer a la categoría y ser de primer nivel."}
```

### 2.1 Listado y detalle

- **GET** `{{baseUrl}}/api/catalog/subcategories?categoriaId={{categoria}}` — sin body. **200**: arreglo que contiene las dos raíces con padre `null` y los dos hijos con sus respectivos padres. Compará por ID, no por orden presumido.
- **GET** `{{baseUrl}}/api/catalog/subcategories/{{raiz}}` — sin body. **200**: `id` igual a `raiz`, `hijosAsociados: 1`, `productosAsociados: 0` y padre `null` antes de crear productos.
- **GET** `{{baseUrl}}/api/public/catalog` — sin body ni autenticación. **200**: en `subcategories` aparecen los nodos con sus `categoriaId` y `subcategoriaPadreId`.

### 2.2 Editar sin trasladar

**PUT** `{{baseUrl}}/api/catalog/subcategories/{{hijo}}`:

```json
{"nombre":"Hijo común editado","descripcion":"Nombre actualizado"}
```

Esperado: **200**, nombre actualizado y `subcategoriaPadreId` todavía igual a `{{raiz}}`. El contrato de edición acepta nombre y descripción; no ofrece traslado de padre.

### 2.3 Rechazos de alta

Todos usan **POST** `{{baseUrl}}/api/catalog/subcategories` con CSRF:

| Caso | JSON de entrada | Respuesta esperada |
|---|---|---|
| Padre inexistente | `{"categoriaId":{{categoria}},"nombre":"Sin padre","subcategoriaPadreId":{{idInexistente}}}` | **404**, `RESOURCE_NOT_FOUND`. Definí `idInexistente` con un entero positivo comprobado como inexistente. |
| Padre de otra categoría | `{"categoriaId":{{categoriaAux}},"nombre":"Padre ajeno","subcategoriaPadreId":{{raiz}}}` | **409**, `RESOURCE_CONFLICT`. |
| Tercer nivel | `{"categoriaId":{{categoria}},"nombre":"Tercer nivel","subcategoriaPadreId":{{hijo}}}` | **409**, `RESOURCE_CONFLICT`. |
| Duplicado entre hermanos | `{"categoriaId":{{categoria}},"nombre":"Hijo común editado","subcategoriaPadreId":{{raiz}}}` | **409**, `RESOURCE_CONFLICT`. |
| Raíz duplicada | `{"categoriaId":{{categoria}},"nombre":"raíz a","subcategoriaPadreId":null}` | **409**, `RESOURCE_CONFLICT`; la comparación normaliza mayúsculas. |

En cada caso verificá que no se agregó un nodo en el listado. Los ejemplos de la tabla son plantillas JSON y se vuelven JSON válido al resolver los IDs numéricos.

## 3. Productos en los tres puntos

Para cada solicitud guardá el `id` devuelto. Las tres solicitudes son **POST** `{{baseUrl}}/api/catalog/products`; cada una espera **201**, `activo: true`, una variante inicial y los valores de categoría y subcategoría indicados. Las respuestas tienen otros campos; comprobá los indicados como fragmentos, no como respuesta completa.

### 3.1 Producto solo en categoría

```json
{"nombre":"Producto solo categoría","categoriaId":{{categoria}},"descripcion":"Prueba","subcategoriaId":null,"varianteInicial":{"precioReferencia":100,"disponible":true}}
```

Esperado: `subcategoriaId: null`. Guardá `id` como `productoCategoria`.

### 3.2 Producto directo en raíz

```json
{"nombre":"Producto directo raíz","categoriaId":{{categoria}},"descripcion":"Prueba","subcategoriaId":{{raiz}},"varianteInicial":{"precioReferencia":110,"disponible":true}}
```

Esperado: `subcategoriaId` igual a `raiz`. Guardá `id` como `productoRaiz`.

### 3.3 Producto en hijo

```json
{"nombre":"Producto en hijo","categoriaId":{{categoria}},"descripcion":"Prueba","subcategoriaId":{{hijo}},"varianteInicial":{"precioReferencia":120,"disponible":true}}
```

Esperado: `subcategoriaId` igual a `hijo`. Guardá `id` como `productoHijo`. Las variantes disponibles permiten verificar también el catálogo público.

### 3.4 Asignación incompatible

**POST** al mismo endpoint:

```json
{"nombre":"Producto inválido","categoriaId":{{categoriaAux}},"subcategoriaId":{{hijo}},"varianteInicial":{"precioReferencia":100,"disponible":true}}
```

Esperado: **400**, `code: "VALIDATION_ERROR"`, mensaje `La subcategoría no pertenece a la categoría indicada.` No se crea producto.

## 4. Filtros administrativos y públicos

Todos son **GET**, sin body. Para las comparaciones usá `page=0&size=20`; en la base aislada solo deben existir los tres productos de esta guía en la categoría principal. Los dos tipos de respuesta contienen `content`, `page`, `size`, `totalElements` y `totalPages`. Compará IDs, no el orden de `content`.

| Filtro | Endpoint administrativo y público | Esperado en cada uno |
|---|---|---|
| Categoría | `/api/catalog/products?categoriaId={{categoria}}&page=0&size=20` y `/api/public/products?categoriaId={{categoria}}&page=0&size=20` | **200**, total 3; contiene `productoCategoria`, `productoRaiz` y `productoHijo`. |
| Raíz | `/api/catalog/products?categoriaId={{categoria}}&subcategoriaId={{raiz}}&page=0&size=20` y `/api/public/products?categoriaId={{categoria}}&subcategoriaId={{raiz}}&page=0&size=20` | **200**, total 2; contiene `productoRaiz` y `productoHijo` una sola vez cada uno; excluye `productoCategoria`. |
| Hijo | `/api/catalog/products?categoriaId={{categoria}}&subcategoriaId={{hijo}}&page=0&size=20` y `/api/public/products?categoriaId={{categoria}}&subcategoriaId={{hijo}}&page=0&size=20` | **200**, total 1; contiene solo `productoHijo`. |
| Combinación incompatible | `/api/catalog/products?categoriaId={{categoriaAux}}&subcategoriaId={{hijo}}` y `/api/public/products?categoriaId={{categoriaAux}}&subcategoriaId={{hijo}}` | **400**, `VALIDATION_ERROR`, mensaje de pertenencia incompatible. |

Anteponé `{{baseUrl}}` a cada ruta. Para verificar paginación, repetí los filtros por raíz en ambos endpoints con `size=1` y `page=0`, luego `page=1`: **200**, `totalElements: 2`, `totalPages: 2`; la unión de IDs es exactamente `productoRaiz` y `productoHijo`, sin repetidos. Si existen otros datos coincidentes, ajustá las expectativas de totales o usá una base aislada.

## 5. Borrados restringidos y conservación

Todas las solicitudes DELETE llevan CSRF y no tienen body.

1. **DELETE** `{{baseUrl}}/api/catalog/subcategories/{{raiz}}` → **409**, `RESOURCE_CONFLICT`; mensaje identifica subcategorías hijas y productos asociados.
2. **DELETE** `{{baseUrl}}/api/catalog/subcategories/{{hijo}}` → **409**, `RESOURCE_CONFLICT`; mensaje identifica productos asociados.
3. **DELETE** `{{baseUrl}}/api/catalog/categories/{{categoria}}` → **409**, `RESOURCE_CONFLICT`; mensaje identifica subcategorías y productos asociados.
4. **GET** `{{baseUrl}}/api/catalog/products/{{productoHijo}}` → **200**, `categoriaId` y `subcategoriaId` siguen siendo `categoria` e `hijo`. Repetí para `productoRaiz` y comprobá su asignación. Los rechazos no deben desvincular ni modificar productos. **GET** del detalle de raíz e hijo confirma que siguen existiendo.

## 6. Reasignación y limpieza de la jerarquía

### 6.1 Quitar subcategorías de los productos

**PUT** `{{baseUrl}}/api/catalog/products/{{productoHijo}}`:

```json
{"nombre":"Producto en hijo","categoriaId":{{categoria}},"descripcion":"Prueba","subcategoriaId":null}
```

Esperado: **200**, `subcategoriaId: null` y categoría principal conservada. Omitir `subcategoriaId` en vez de enviarlo en `null` conserva la asignación existente: no sirve para esta limpieza.

**PUT** `{{baseUrl}}/api/catalog/products/{{productoRaiz}}`:

```json
{"nombre":"Producto directo raíz","categoriaId":{{categoria}},"descripcion":"Prueba","subcategoriaId":null}
```

Esperado: **200**, `subcategoriaId: null`. No envíes `precioReferencia` ni `disponible` al editar datos del producto: el precio y la disponibilidad se gestionan por variante.

### 6.2 Borrar hijos y raíces

En este orden, cada **DELETE** espera **204 sin cuerpo**:

1. `{{baseUrl}}/api/catalog/subcategories/{{hijo}}`
2. `{{baseUrl}}/api/catalog/subcategories/{{hijoB}}`
3. `{{baseUrl}}/api/catalog/subcategories/{{raiz}}`
4. `{{baseUrl}}/api/catalog/subcategories/{{raizB}}`

Luego **GET** de `{{hijo}}` y `{{raiz}}` espera **404**, `RESOURCE_NOT_FOUND`. La categoría principal todavía contiene los tres productos: **DELETE** de `{{categoria}}` debe devolver **409**, aunque ya no tenga subcategorías.

### 6.3 Mover los productos para liberar la categoría

Ejecutá los tres **PUT** siguientes; cada uno espera **200**, `categoriaId` igual a `categoriaAux` y `subcategoriaId: null`:

- `{{baseUrl}}/api/catalog/products/{{productoCategoria}}` con `{"nombre":"Producto solo categoría","categoriaId":{{categoriaAux}},"descripcion":"Prueba","subcategoriaId":null}`.
- `{{baseUrl}}/api/catalog/products/{{productoRaiz}}` con `{"nombre":"Producto directo raíz","categoriaId":{{categoriaAux}},"descripcion":"Prueba","subcategoriaId":null}`.
- `{{baseUrl}}/api/catalog/products/{{productoHijo}}` con `{"nombre":"Producto en hijo","categoriaId":{{categoriaAux}},"descripcion":"Prueba","subcategoriaId":null}`.

Finalmente **DELETE** `{{baseUrl}}/api/catalog/categories/{{categoria}}` → **204 sin cuerpo**. La categoría auxiliar y los tres productos quedan en la base; no se pueden eliminar físicamente mediante un endpoint de productos. Desactivarlos no libera la categoría para borrado. Al terminar, descartá o reinicializá la base aislada según el procedimiento del entorno.

## Resultado a registrar

Anotá fecha, entorno, versión del backend, casos ejecutados, estado obtenido y evidencias sin credenciales ni cookies. Un 401/403 puede indicar sesión, permisos o CSRF; no lo confundas con un rechazo de negocio. Si un caso falla, conservá cuerpo y requestId, analizá la causa y no lo marques como aprobado solo porque otros casos pasan.
