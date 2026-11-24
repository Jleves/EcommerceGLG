# Validación MFA en navegador

Este recorrido usa React/Vite, Spring Boot por HTTP, MySQL 8.4 y Mailpit SMTP reales. Crea tres cuentas efímeras (USER, ADMIN y SUPER_ADMIN) en una base aislada. No usa las cuentas ni la configuración local de desarrollo.

Requisitos: Java 21, Docker activo, Node y dependencias de frontend (`npm ci`). Instalar Chromium con `npx playwright install chromium`, o seleccionar un navegador instalado con `MFA_BROWSER_CHANNEL=msedge` / `chrome`.

Desde `Backend/spring-starter`:

```powershell
# Opcional: usar Edge instalado en Windows.
$env:MFA_BROWSER_CHANNEL = 'msedge'
.\mvnw.cmd '-Dtest=MfaBrowserIT' test
```

La prueba falla si falta Docker o navegador; no se omite silenciosamente. `mvnw verify` ejecuta la suite habitual; el recorrido se invoca por separado porque necesita navegador y dependencias Node. Vite utiliza un puerto libre y preserva Host en el proxy para mantener el mismo origen. No modifica el servidor de desarrollo existente. MySQL y Mailpit se eliminan al finalizar; Node cierra navegador y Vite en `finally`.

Por cada rol: login sin MFA → activar con contraseña y código recibido por SMTP → login con código → logout → login con código → desactivar → login sin código. Comprueba cookie HttpOnly y Path, ausencia de access token antes del código, rechazo de `/me`, almacenamiento web vacío, notificaciones de ambos cambios y estado persistido final (MFA desactivado, versión 2).

Solo el contexto de esta prueba desactiva TLS/autenticación SMTP para Mailpit local. La configuración productiva sigue exigiendo STARTTLS. No se acredita entrega de un proveedor externo ni TLS productivo con este recorrido. Los errores de SMTP, reenvío, códigos inválidos, respuesta perdida y carreras se complementan con las suites backend y React.

## Gestión administrativa T11

Desde `Backend/spring-starter`, con Java 21, Docker, dependencias Node y Edge/Chromium disponibles:

```powershell
$env:ADMIN_BROWSER_CHANNEL = 'msedge' # omitir para Chromium de Playwright
.\mvnw.cmd '-Dtest=AdminUserBrowserIT' test
```

`AdminUserBrowserIT` inicia una base MySQL 8.4 vacía, aplica Flyway, inicia Mailpit y Spring Boot por HTTP y ejecuta `admin-user-lifecycle.mjs` en Vite/Playwright. Comprueba los tres roles, alta, listado, detalle, activación y desactivación MFA del titular por correo, conflicto de cambio de email con MFA, baja y reactivación con credenciales anteriores inválidas, cambio de email permitido y respuesta perdida después de commit con una sola mutación. El test Java comprueba el estado final persistido. Es optativo, falla si no hay Docker o navegador y cierra sus recursos al terminar.

## Métricas del ecommerce V1

Requiere Java 21, Docker activo con acceso al motor, Node, dependencias de frontend (`npm ci`) y un navegador. El predeterminado es Chromium de Playwright (`npx playwright install chromium` desde el frontend). También se puede usar Edge instalado con `METRICS_BROWSER=edge`. Para ejecutar con Firefox o WebKit, instalar el motor correspondiente con Playwright y seleccionar `firefox` o `webkit`.

Desde `Backend/spring-starter`:

```powershell
$env:METRICS_BROWSER = 'edge' # omitir para Chromium de Playwright
.\mvnw.cmd '-Dtest=MetricsBrowserIT' test
```

El ejecutor aplica Flyway en un MySQL 8.4 descartable y levanta Spring HTTP, Vite y el control del reloj de pruebas en puertos locales libres. Usa cuentas efímeras, React real y cookies de navegador. Corre dos casos con fixtures aisladas. `metrics-interactions.mjs` conserva la regresión de T2. `metrics-lifecycle.mjs` verifica T5.

- T5 debe mostrar tres búsquedas, una sin resultados y dos en el grupo `cemento`. Los inicios pasan de dos a tres tras la inactividad y a cuatro al navegar con una sesión de métricas propia del personal. Al cierre, P1 tiene cuatro sesiones, P2 una, C dos y S1 y S2 una cada una. MySQL confirma los totales, las fechas y las horas. El panel muestra la misma distribución por hora y día.
- Se comprueban reintentos después de commit, pestañas, permisos, credenciales rechazadas, CSRF, cookie bloqueada, captura deshabilitada y fallo real de escritura. La prueba intercepta la navegación a WhatsApp antes de salir del entorno local. El panel se revisa a 360 y 1280 px con la jerarquía navegable por teclado.

El recorrido es optativo y falla explícitamente si falta infraestructura. El resultado esperado en Surefire es **dos pruebas, cero fallidas y cero omitidas**. El archivo `target/surefire-reports/com.ashenox.starter.metrics.MetricsBrowserIT.txt` resume los resultados. El XML de la misma clase incluye el diagnóstico del navegador. En `target/metrics-browser` quedan las capturas del panel para revisar el render. Los fallos de prueba se inducen sólo en el contenedor descartable y los ejecutores cierran los recursos al terminar.

## Ciclo de combos

Desde `Backend/spring-starter`, con Java 21, Docker activo y Node con las dependencias del frontend instaladas:

```powershell
$env:COMBOS_BROWSER_CHANNEL = 'msedge' # Omitir si se instaló Chromium de Playwright.
.\mvnw.cmd '-Dtest=ComboBrowserIT' test
```

`ComboBrowserIT` arranca Spring y Vite en puertos locales libres, aplica Flyway en MySQL 8.4 y ejecuta `combos-lifecycle.mjs`. Usa una cuenta `USER` efímera y un contexto de comprador anónimo. El almacenamiento local simula un fallo en la segunda escritura WebP. Playwright reproduce la recuperación de la galería, la publicación, el carrito anterior y mixto, las consultas directas y mixtas a WhatsApp, la pausa, la reactivación y el borrado. Intercepta las navegaciones a WhatsApp y sirve los WebP generados desde un directorio temporal. Java comprueba la limpieza y la conservación de las imágenes del producto.

Para comprobar el S3 y CloudFront de staging del Sprint 3, dejá disponible el acceso AWS de prueba en el proceso mediante la cadena estándar del SDK. Si usás un perfil con nombre, definí `AWS_PROFILE` con su alias. Ejecutá desde el backend:

```powershell
.\mvnw.cmd '-Dtest=ComboImageStagingIT' '-DcombosStaging=true' test
```

La prueba usa MySQL descartable, archivos sintéticos y las claves generadas para sus dos combos. Comprueba escritura, lectura autenticada, entrega WebP y limpieza por el job de la aplicación. Registra el estado de CloudFront inmediatamente después de limpiar S3. Si falla un paso, intenta retirar los objetos de esa misma corrida y conserva el fallo original. La prueba falla explícitamente cuando falta el acceso requerido.

Cada ejecutor debe contar una prueba ejecutada y cero omitidas. Los archivos `target/surefire-reports/*ComboBrowserIT*` y `target/surefire-reports/*ComboImageStagingIT*` contienen sus resultados y los hitos de verificación.
