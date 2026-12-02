# GLG Corralón

Base técnica del ecommerce de GLG Construcciones. El frontend usa React/Vite y el backend Spring Boot con MySQL. La venta de la V1 termina en una consulta por WhatsApp; no incluye pagos online.

## Estado

Este repositorio se creó a partir de una copia de `spring-starter`, sin su historial Git ni sus logs o artefactos. Incluye catálogo público, administración, autenticación y MFA por correo. La autenticación, el MFA y la gestión de usuarios pasaron pruebas locales de integración. Ver [Sprint 1](docs/sprint-1.md), [evidencia de validación](docs/validacion-sprint-1.md) y [backlog para Trello](docs/trello-backlog.md).

## Desplegar en una VPS

El [manual de despliegue en Ubuntu](deploy/MANUAL_VPS.md) cubre la primera instalación, las actualizaciones con Git y Compose, HTTPS con Nginx, el backup cifrado por correo y su restauración de prueba. Incluye los requisitos de seguridad para abrir la tienda al público.

## Ejecutar con Docker Desktop

Usá Docker Desktop con contenedores Linux. El Compose de aplicación levanta `frontend` (React servido por Nginx) y `backend` (Spring Boot). El Compose de base levanta `mysql` con un volumen persistente.

Completá `deploy/docker.app.env` con las variables de la aplicación y `deploy/docker.db.env` con las de MySQL. Git ignora ambos archivos. En un checkout nuevo, desde la raíz del repositorio, podés crearlos a partir de las plantillas si faltan.

```powershell
if (-not (Test-Path deploy/docker.app.env)) {
    Copy-Item deploy/docker.app.env.example deploy/docker.app.env
}
if (-not (Test-Path deploy/docker.db.env)) {
    Copy-Item deploy/docker.db.env.example deploy/docker.db.env
}
```

Si ya usabas `deploy/docker.env`, pasá sus valores a los dos archivos nuevos. Conservá las credenciales de MySQL si querés reutilizar el volumen, y las claves JWT y MFA para conservar las sesiones y los desafíos existentes. Para el Compose local, agregá en `docker.app.env` las variables `URL_DB=jdbc:mysql://mysql:3306/glg_corralon`, `USERNAME_DB` y `PASSWORD_DB` con la base, el usuario y la contraseña definidos en `docker.db.env`, y `COOKIE_SECURE=false` para HTTP local. La contraseña de `root` se pasa únicamente a MySQL.

Para un entorno nuevo, definí las contraseñas de MySQL y generá dos claves independientes, una para `JWT_SECRET` y otra para `MFA_HMAC_SECRET`. En PowerShell, este bloque genera dos valores Base64 de 32 bytes.

```powershell
$glgRandom = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try {
    1..2 | ForEach-Object {
        $glgKey = New-Object byte[] 32
        $glgRandom.GetBytes($glgKey)
        [Convert]::ToBase64String($glgKey)
    }
} finally {
    $glgRandom.Dispose()
}
```

Para probar el correo, configurá `EMAIL_HOST`, `EMAIL_PORT`, `EMAIL_USERNAME` y `EMAIL_PASSWORD` con un SMTP externo de pruebas que acepte autenticación y STARTTLS. `EMAIL_USERNAME` también se usa como remitente. Para probar el arranque y el login sin envío de correo, podés dejar los dominios `.invalid` de la plantilla y asignar un valor ficticio a `EMAIL_PASSWORD`. Los valores de S3 y CloudFront incluidos sirven para arrancar y navegar sin imágenes cargadas.

La validación local con SMTP de prueba cubre MFA y recuperación de contraseña. Con tu proveedor externo queda pendiente confirmar la recepción de ambos correos usando un buzón de prueba.

Si necesitás una cuenta inicial en una base nueva, configurá `INIT_SUPERADMIN_ENABLED=true`, `INIT_SUPERADMIN_EMAIL` y `INIT_SUPERADMIN_PASSWORD` (12 a 72 caracteres). Una vez creada la cuenta, desactivá esa opción, borrá la contraseña de bootstrap del archivo y volvé a ejecutar el `up` de la aplicación para aplicar el cambio.

Creá la red compartida si todavía falta. Después levantá MySQL y esperá a que esté listo antes de iniciar la aplicación. Flyway aplica las migraciones al arrancar Spring.

```powershell
docker network create --internal glg-corralon-db
docker compose --env-file deploy/docker.db.env -f deploy/compose.db.yml up --wait --wait-timeout 180
docker compose --env-file deploy/docker.db.env --env-file deploy/docker.app.env -f deploy/compose.app.yml up --build --remove-orphans --wait --wait-timeout 180
```

Abrí [GLG Corralón](http://127.0.0.1:8088). Para cambiar el puerto, editá `GLG_HTTP_PORT`. Usá `127.0.0.1` para Docker y `localhost` para Vite, así el navegador mantiene separadas las cookies. Nginx sirve React y reenvía `/api` a Spring desde el mismo origen. `--remove-orphans` retira el contenedor combinado `app` si quedó en el proyecto de aplicación anterior.

Para revisar el arranque o diagnosticar un fallo, consultá los logs de ambos proyectos.

```powershell
docker compose --env-file deploy/docker.db.env --env-file deploy/docker.app.env -f deploy/compose.app.yml logs -f frontend backend
docker compose --env-file deploy/docker.db.env -f deploy/compose.db.yml logs -f mysql
```

Para apagar el entorno y conservar los datos de prueba, bajá la aplicación y luego MySQL. El volumen y la red compartida quedan disponibles para el próximo arranque. Las variables de inicialización de MySQL se aplican cuando el volumen está vacío.

```powershell
docker compose --env-file deploy/docker.db.env --env-file deploy/docker.app.env -f deploy/compose.app.yml down
docker compose --env-file deploy/docker.db.env -f deploy/compose.db.yml down
```

## Ejecutar localmente sin Docker

- Java 21, Node.js y MySQL.
- Backend: configurar variables equivalentes a `deploy/backend.env.example` con valores locales reales; desde `Backend/spring-starter`, ejecutar `./mvnw.cmd spring-boot:run` en Windows. Spring aplica las migraciones Flyway al iniciar.
- Frontend: desde `Frontend/react-starter`, ejecutar `npm ci` y `npm run dev`. Vite reenvía `/api` a `http://localhost:8080`.
- Para pruebas sin MySQL ni SMTP reales, el backend tiene perfil `test` con H2 y simulaciones; ese resultado no equivale a una validación de despliegue.

No guardar contraseñas, claves JWT/MFA ni credenciales SMTP en el repositorio. El archivo de `deploy` es solo una plantilla con marcadores.

## Pruebas

Desde `Backend/spring-starter`: `./mvnw.cmd test` y `./mvnw.cmd package` con Java 21.

Desde `Frontend/react-starter`: `npm ci`, `npm test`, `npm run lint` y `npm run build`.

Las pruebas con MySQL Testcontainers y Mailpit requieren Docker. Los recorridos de navegador se invocan aparte según [e2e/README](Frontend/react-starter/e2e/README.md). El procedimiento de MFA está en [Operación MFA](deploy/OPERACION_MFA.md).

