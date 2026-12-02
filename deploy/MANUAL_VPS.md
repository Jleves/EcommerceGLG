# GLG Corralón en una VPS

**Docker genera el `.jar` durante el build.** El [Dockerfile del backend](../Backend/spring-starter/Dockerfile) usa Java 21 y el wrapper de Maven para empaquetar Spring, y copia el resultado a la imagen final. El [Dockerfile del frontend](../Frontend/react-starter/Dockerfile) ejecuta `npm ci` y `npm run build`, y copia React a una imagen de Nginx. Para desplegar necesitás Git y Docker en la VPS. Podés dejar Java, Maven y Node en el entorno de desarrollo o CI. El build de la imagen omite las pruebas de Maven.

**Cómo usar el manual.** Para una VPS nueva, seguí los pasos 1 a 6. Para publicar cambios en una VPS ya configurada, andá al [paso 7](#7-actualizar-con-git-pull). El [listado de seguridad](#8-requisitos-de-seguridad-de-la-vps) sirve para revisar la instalación antes de abrirla al público.

Los ejemplos suponen **Ubuntu Server 24.04 LTS, Bash, un usuario llamado `deploy` con sudo, una VPS dedicada y un dominio que apunta directamente a ella**. Reemplazá el dominio, la IP administrativa, el remoto Git, la rama y los datos de correo por los tuyos. Si ya hay sitios, un proxy, contenedores o una base en la VPS, inventarialos y conservá sus configuraciones y volúmenes antes de incorporar GLG. Este procedimiento se preparó desde el repositorio. Su ejecución en destino queda a cargo del operador.

## 1. Preparar el servidor y el acceso

1. En el panel del proveedor activá MFA, guardá los códigos de recuperación y probá la consola de rescate. Creá el usuario administrativo si hace falta (`sudo adduser deploy`, `sudo usermod -aG sudo deploy`). Instalá tu **clave pública** SSH en esa cuenta y comprobá el acceso y `sudo -v` desde una segunda terminal. Conservá la primera sesión abierta mientras ajustás SSH y el firewall.
2. Protegé SSH con una configuración en `/etc/ssh/sshd_config.d/00-glg.conf`. Para el acceso por clave del ejemplo usá `PubkeyAuthentication yes`, `PasswordAuthentication no`, `KbdInteractiveAuthentication no` y `PermitRootLogin no`, cada directiva en su propia línea. Validá con `sudo sshd -t`, revisá los valores efectivos con `sudo sshd -T`, aplicá con `sudo systemctl reload ssh` y probá otra conexión. [Guía de OpenSSH de Ubuntu](https://ubuntu.com/server/docs/how-to/security/openssh-server/)
3. En el firewall del proveedor y en UFW permití SSH desde tu IP fija o VPN, y TCP 80/443 para la web. Con SSH en 22, los comandos para una VPS nueva son los siguientes. Sustituí el CIDR de ejemplo **antes** de activar UFW. Si usás IPv6 para administrar, agregá también su regla.

   ```bash
   sudo ufw default deny incoming
   sudo ufw default allow outgoing
   sudo ufw allow from 203.0.113.10/32 to any port 22 proto tcp
   sudo ufw allow 80/tcp
   sudo ufw allow 443/tcp
   sudo ufw enable
   sudo ufw status verbose
   ```

4. Aplicá las actualizaciones del SO, reiniciá si corresponde y comprobá que podés volver a entrar. Instalá los paquetes del manual y **Docker Engine con Buildx y el plugin Compose** siguiendo el apartado de instalación vía repositorio APT de Docker. Para estos comandos, agregá únicamente al operador de confianza al grupo `docker` (`sudo usermod -aG docker deploy`) y abrí una sesión nueva. Ese grupo equivale a acceso root. [Instalación oficial de Docker en Ubuntu](https://docs.docker.com/engine/install/ubuntu/)

   ```bash
   sudo apt update
   sudo apt install git nginx certbot python3-certbot-nginx python3 age gzip openssl ca-certificates curl
   sudo systemctl enable --now docker nginx
   docker version
   docker compose version
   docker buildx version
   df -h / /var/lib/docker
   free -h
   ```

5. Configurá el registro DNS A del dominio. Publicá AAAA solo si configuraste IPv6 de extremo a extremo. Comprobá desde otra conexión que el dominio resuelva a esta VPS. Verificá salida hacia Git, registros de imágenes, dependencias Maven/npm, SMTP y S3. Reservá disco para imágenes anteriores, MySQL y respaldos, y memoria suficiente para compilar con la aplicación en marcha.

## 2. Traer el código y configurar los secretos

Desde tu PC, conectate con `ssh deploy@IP_DE_LA_VPS`. Como `deploy`, usá una **rama publicada y probada** que contenga este manual y `deploy/vps/`. En un repo privado, configurá una clave de despliegue de solo lectura y verificá la huella SSH del servidor Git. Un commit que solo existe en tu PC no llega a la VPS con `git pull`.

```bash
sudo install -d -o deploy -g deploy -m 750 /opt/glg
read -rp 'URL del repositorio: ' REPO
read -rp 'Rama publicada para desplegar: ' RAMA
git clone --branch "$RAMA" --single-branch "$REPO" /opt/glg
cd /opt/glg
git status --short --branch
git rev-parse HEAD
umask 077
for tipo in app db; do
  archivo="deploy/docker.$tipo.env"
  if [ ! -e "$archivo" ]; then install -m 600 "$archivo.example" "$archivo"; fi
done
chmod 600 deploy/docker.{app,db}.env
```

Editá ambos archivos con un editor privado. Git los ignora. Guardá una copia recuperable de los secretos en tu gestor de contraseñas. El archivo `backend.env.example` es una referencia de variables. Los Compose cargan los archivos con los nombres del bloque anterior.

| Archivo | Qué completar |
| --- | --- |
| `docker.db.env` | Dejá `MYSQL_DATABASE=glg_corralon` y `MYSQL_USER=glg_corralon`. Generá contraseñas distintas para `MYSQL_PASSWORD` y `MYSQL_ROOT_PASSWORD`. Para cada una podés usar `openssl rand -hex 32` en una terminal privada. MySQL inicializa estas credenciales al crear el volumen. En una base existente, recuperá los valores vigentes. |
| `docker.app.env` · claves | Generá `JWT_SECRET` y `MFA_HMAC_SECRET` ejecutando `openssl rand -base64 32` por separado para cada una. Conservá las claves entre publicaciones. Dejá `GLG_HTTP_PORT=8088` para que coincida con el proxy. |
| `docker.app.env` · correo | Configurá `EMAIL_HOST`, `EMAIL_PORT=587`, `EMAIL_USERNAME` (remitente autorizado) y `EMAIL_PASSWORD` de un SMTP con STARTTLS. Agregá `EMAIL_VERIFICATION_BASE_URL=https://tienda.example.com` y `FRONTEND_BASE_URL=https://tienda.example.com` con tu dominio real. Para valores literales que contienen `$`, usá comillas simples según la sintaxis de Compose. |
| `docker.app.env` · imágenes | Asigná el bucket real a `IMAGE_S3_BUCKET`, `AWS_REGION=us-east-1` y el origen de CloudFront a `IMAGE_CLOUDFRONT_BASE_URL` (HTTPS, sin barra final). La aplicación valida esa región. Dale al SDK de AWS credenciales con permisos específicos sobre los objetos del catálogo, mediante el rol del entorno o un mecanismo equivalente. Verificá una carga y su lectura. Los valores `.invalid` solo sirven para pruebas. |
| `docker.app.env` · administración | En una base vacía, si necesitás crear el primer administrador, usá `INIT_SUPERADMIN_ENABLED=true`, tu `INIT_SUPERADMIN_EMAIL` y una `INIT_SUPERADMIN_PASSWORD` única de 12 a 72 caracteres. En el paso 3 se retiran esos datos de arranque. Mantené el perfil Spring de producción libre de `test`. |

**Conexión con MySQL.** El [Compose base de aplicación](compose.app.yml) carga únicamente `docker.app.env` en el backend. El [complemento de VPS](vps/compose.app.yml) toma el nombre de base, usuario y contraseña desde `docker.db.env` y arma `URL_DB=jdbc:mysql://mysql:3306/…`, `USERNAME_DB` y `PASSWORD_DB`. También fuerza cookies seguras. La contraseña root queda en el servicio MySQL.

## 3. Levantar MySQL y construir la aplicación

Desde `/opt/glg`, definí estos dos atajos en Bash. Podés guardarlos en `~/.bash_aliases` del usuario `deploy`. Resuelven las rutas desde la raíz del repo incluso después de reconectarte. Los complementos de VPS agregan reinicio automático de los tres contenedores.

```bash
db()  (cd /opt/glg && docker compose --env-file deploy/docker.db.env -f deploy/compose.db.yml -f deploy/vps/compose.db.yml "$@")
app() (cd /opt/glg && docker compose --env-file deploy/docker.db.env --env-file deploy/docker.app.env -f deploy/compose.app.yml -f deploy/vps/compose.app.yml "$@")
```

Ejecutá cada línea y seguí cuando termine bien. `config -q` valida sin imprimir valores secretos. Si la red ya existe, comprobá que es interna y pertenece a este proyecto. Si figura `false`, revisá su uso antes de continuar.

```bash
db config -q
app config -q
docker network inspect glg-corralon-db >/dev/null 2>&1 || docker network create --internal glg-corralon-db
docker network inspect glg-corralon-db --format '{{.Internal}}'
db up -d --wait --wait-timeout 240
app build
app up -d --wait --wait-timeout 240
db ps
app ps
curl -fsS -o /dev/null -w '%{http_code}\n' http://127.0.0.1:8088/
curl -fsS -o /dev/null -w '%{http_code}\n' http://127.0.0.1:8089/api/auth/csrf
```

Esperá tres servicios saludables y dos respuestas 200. MySQL usa el volumen persistente `mysql-data` del proyecto de base. Spring ejecuta Flyway al arrancar. Si falla, revisá `db logs --tail=80 mysql` y `app logs --tail=120 backend frontend` en la VPS. Comprobá credenciales, migraciones, espacio y variables obligatorias. **Conservá el volumen** durante actualizaciones y diagnóstico. `down -v` puede borrar la base.

Si habilitaste el bootstrap, confirmá en el log que se creó el administrador. Cambiá `INIT_SUPERADMIN_ENABLED=false`, vaciá el email y la contraseña de bootstrap y aplicá `app up -d --wait --wait-timeout 240`. El usuario creado se conserva.

## 4. Publicar bajo HTTPS con Nginx

Hay dos Nginx. **El de la VPS** recibe al navegador por 443, maneja el certificado y elige el destino. **El del contenedor** ya viene en la imagen del frontend y sirve los archivos de React.

| Pedido que recibe la VPS | Destino en esta configuración |
| --- | --- |
| `https://tu-dominio/` y rutas de React | Nginx de la VPS → `127.0.0.1:8088` → Nginx del frontend |
| `https://tu-dominio/api/…` | Nginx de la VPS → `127.0.0.1:8089` → Spring en el puerto interno 8080 |
| Consultas SQL de Spring | Red Docker interna `glg-corralon-db` → `mysql:3306` |

La ruta pública de la API va directamente a Spring porque el [Nginx del frontend](../Frontend/react-starter/nginx.conf) limpia la IP reenviada en su configuración local. El proxy público reemplaza los encabezados de origen e IP y Spring los procesa con `SERVER_FORWARD_HEADERS_STRATEGY=framework`. Dejá `MFA_TRUSTED_PROXY_ADDRESSES` vacío en esta topología. Si agregás un CDN o balanceador delante, revisá la cadena de confianza y el límite de login por IP antes de habilitarlo.

1. Creá `/etc/nginx/sites-available/glg` con este bloque temporal y tu dominio. Durante la emisión del certificado el sitio responde en mantenimiento.

   ```nginx
   server {
       listen 80;
       listen [::]:80;
       server_name tienda.example.com;
       location / { return 503; }
   }
   ```

2. Activá el sitio y emití el certificado. Sustituí el dominio también en el comando. Certbot te pedirá un correo de contacto. Debe poder validar el dominio por el puerto 80 público. [Instrucciones de Certbot para Nginx](https://certbot.eff.org/instructions?ws=nginx&os=snap)

   ```bash
   sudo ln -s /etc/nginx/sites-available/glg /etc/nginx/sites-enabled/glg
   sudo nginx -t && sudo systemctl reload nginx
   sudo certbot --nginx --redirect -d tienda.example.com
   sudo certbot renew --dry-run
   systemctl list-timers --all | grep -i certbot
   ```

3. Instalá las rutas y un formato de log que omite las consultas de la URL (pueden contener tokens). Ejecutá desde la raíz del repo.

   ```bash
   sudo install -m 644 deploy/vps/nginx-rutas.conf /etc/nginx/snippets/glg-rutas.conf
   sudoedit /etc/nginx/conf.d/glg-log.conf
   ```

   Guardá esta directiva en el archivo de formato.

   ```nginx
   log_format glg '$remote_addr "$request_method $uri" $status';
   ```

4. En `/etc/nginx/sites-available/glg`, dentro del bloque **HTTPS** que armó Certbot, reemplazá **solo** el `location / { return 503; }` por estas líneas. Sustituí el CIDR por el de tu conexión o VPN. Conservá el certificado y la redirección HTTP. Para un dominio público canónico agregá en ese bloque `if ($host != tienda.example.com) { return 444; }` con tu dominio.

   ```nginx
   allow 203.0.113.10/32;
   deny all;
   include /etc/nginx/snippets/glg-rutas.conf;
   ```

5. Ejecutá `sudo nginx -t && sudo systemctl reload nginx`. Desde la IP permitida, probá HTTP (debe redirigir a HTTPS), el catálogo y `https://tu-dominio/api/auth/csrf` (200). En el navegador comprobá login, un POST con CSRF, cookie `Secure`, MFA y recuperación en un buzón de prueba. Probá subir y leer una imagen y que “Pedir presupuesto” abra el WhatsApp correcto. Un 502 apunta al puerto o servicio de destino. Para un 403 revisá primero la lista de IP permitidas, el dominio, esquema y CSRF.
6. Mantené el ingreso restringido hasta completar el primer backup y su restauración. Para abrir, quitá las dos directivas `allow` y `deny`, validá con `sudo nginx -t` y recargá Nginx. Confirmá desde otra conexión que HTTPS funciona y que 3306, 8080, 8088 y 8089 son inaccesibles tanto por IPv4 como por IPv6.

## 5. Enviar un backup cifrado a tu casilla todos los días

El [script de backup](vps/backup-mysql.sh) lee la base de la aplicación con `mysqldump`, comprime y cifra en un flujo continuo, y envía el archivo `.sql.gz.age` como adjunto usando SMTP con STARTTLS y verificación del certificado. Incluye tablas, datos, triggers e historial de Flyway. La copia consistente supone tablas InnoDB y ausencia de cambios de esquema durante el dump. Programá los deploys fuera de ese horario. Si incorporás rutinas o eventos, ampliá el dump y ensayá sus permisos. [Referencia de mysqldump](https://dev.mysql.com/doc/refman/8.4/en/mysqldump.html)

1. **En tu computadora de recuperación**, con `age` instalado, generá el par de claves. Guardá el archivo de identidad y otra copia protegida fuera de la VPS y del correo. Subí a la configuración de la VPS únicamente el destinatario público que empieza con `age1`. Perder la clave privada impide recuperar las copias. [Uso de age](https://github.com/FiloSottile/age)

   ```bash
   age-keygen -o glg-recuperacion.key
   age-keygen -y glg-recuperacion.key
   ```

2. En la VPS, instalá el script y creá el archivo de configuración privado para systemd. Usá un remitente autorizado por tu proveedor y una casilla receptora con MFA y espacio disponible. Una credencial SMTP exclusiva permite rotarla sin afectar al correo de login. Este ejemplo requiere un proveedor que permita usuario y contraseña de aplicación por STARTTLS.

   ```bash
   cd /opt/glg
   sudo install -m 755 deploy/vps/backup-mysql.sh /usr/local/sbin/glg-backup
   sudo install -d -m 700 /etc/glg
   sudo touch /etc/glg/backup.env
   sudo chmod 600 /etc/glg/backup.env
   sudoedit /etc/glg/backup.env
   ```

   ```ini
   AGE_RECIPIENT=age1_REEMPLAZAR_POR_LA_CLAVE_PUBLICA
   BACKUP_TO=tu-casilla@example.com
   BACKUP_FROM=backups@example.com
   BACKUP_SMTP_HOST=smtp.example.com
   BACKUP_SMTP_PORT=587
   BACKUP_SMTP_USER=backups@example.com
   BACKUP_SMTP_PASSWORD=REEMPLAZAR
   MAX_MESSAGE_BYTES=20000000
   ```

   Ajustá el límite al menor de los que aceptan remitente y destinatario. El script comprueba el tamaño del **mensaje completo**, incluida la expansión del adjunto al codificarlo. La cuenta destinada a backups solo necesita poder enviar.

3. Creá `/etc/systemd/system/glg-backup.service` con este contenido. systemd lee el archivo de secretos como root, ejecuta el trabajo como `deploy` y crea `/var/lib/glg-backup` con permisos privados.

   ```ini
   [Unit]
   Description=Backup cifrado de MySQL de GLG por correo
   After=docker.service network-online.target
   Wants=network-online.target
   Requires=docker.service

   [Service]
   Type=oneshot
   User=deploy
   SupplementaryGroups=docker
   EnvironmentFile=/etc/glg/backup.env
   StateDirectory=glg-backup
   StateDirectoryMode=0700
   UMask=0077
   ExecStart=/usr/local/sbin/glg-backup
   ```

4. Creá `/etc/systemd/system/glg-backup.timer`. El ejemplo corre a las **03:15 de Argentina** cada día. `Persistent=true` recupera una ejecución omitida cuando la VPS vuelve a encenderse.

   ```ini
   [Unit]
   Description=Backup diario de GLG

   [Timer]
   OnCalendar=*-*-* 03:15:00 America/Argentina/Buenos_Aires
   Persistent=true

   [Install]
   WantedBy=timers.target
   ```

5. Validá las unidades, hacé un envío manual y comprobá en **tu casilla** que llegó el adjunto. Después del ensayo de restauración del paso 6, dejá activo el timer.

   ```bash
   sudo systemd-analyze verify /etc/systemd/system/glg-backup.{service,timer}
   sudo systemctl daemon-reload
   sudo systemctl start glg-backup.service
   sudo journalctl -u glg-backup.service -n 20 --no-pager
   ```

   Una vez restaurado el adjunto, ejecutá `sudo systemctl enable --now glg-backup.timer` y comprobá la próxima ejecución con `systemctl list-timers --all glg-backup.timer`.

**Qué vigilar.** El éxito en el journal significa que el SMTP aceptó el mensaje. Configurá una alerta independiente por fallo del servicio o ausencia de copia recibida en 26 horas. Si SMTP falla o el adjunto supera el límite, el servicio marca error y conserva el cifrado en `/var/lib/glg-backup`. Asegurá esa copia fuera de la VPS, corregí el problema y repetí el envío con una nueva ejecución. Si el tamaño supera de forma permanente lo que admite el correo, guardá el cifrado en almacenamiento privado externo y usá la casilla para confirmar la copia. Vigilá disco y cuota del buzón. Después de cada envío exitoso el script elimina los archivos locales de más de siete días; definí una retención separada en el buzón (por ejemplo, 30 días).

**Alcance de la recuperación.** Este adjunto cubre la base MySQL de GLG. Respaldá por separado los objetos de imágenes en S3 (versionado y recuperación probada), los secretos en un gestor y la configuración de Nginx/systemd y del proveedor. Para recuperar una instalación completa necesitás también el commit publicado y las versiones de imágenes. Con una copia diaria podés perder hasta un día de escrituras si todas las ejecuciones tienen éxito.

## 6. Probar la restauración antes de abrir el sitio

En **otro equipo Linux de recuperación**, con Docker, `age`, la identidad privada y el adjunto descargado de la casilla, creá un MySQL 8.4 vacío y descartable. Estos comandos usan un nombre nuevo, sin puertos ni conexión con producción. Usá Bash y ejecutá un bloque a la vez. Si algún paso falla, detené el ensayo.

```bash
read -rp 'Ruta al adjunto .sql.gz.age: ' COPIA
read -rp 'Ruta a la identidad age: ' IDENTIDAD
PRUEBA="glg-restore-$(date +%s)"
export MYSQL_ROOT_PASSWORD="$(openssl rand -hex 32)"
docker run -d --name "$PRUEBA" --network none -e MYSQL_ROOT_PASSWORD \
  -e MYSQL_DATABASE=glg_corralon mysql:8.4
unset MYSQL_ROOT_PASSWORD
# Repetí hasta obtener 1. La conexión TCP evita el servidor temporal de inicialización.
docker exec "$PRUEBA" sh -ec 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -h127.0.0.1 -uroot -Nse "SELECT 1"'
```

```bash
set -o pipefail
age -d -i "$IDENTIDAD" "$COPIA" | gzip -dc | docker exec -i "$PRUEBA" \
  sh -ec 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot glg_corralon'
```

Para verificar la importación, consultá el historial y los conteos en **esa** base.

```bash
docker exec -i "$PRUEBA" sh -ec 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot glg_corralon' <<'SQL'
SELECT version, success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 5;
SELECT COUNT(*) AS usuarios FROM users;
SELECT COUNT(*) AS productos FROM products;
SQL
```

Contrastá migraciones y conteos con los registrados al tomar la copia. En una tienda recién creada puede haber cero productos. Registrá fecha del adjunto, resultado y tiempo de recuperación. Cuando termines, verificá el nombre con `docker inspect --format '{{.Name}}' "$PRUEBA"` y eliminá solo el contenedor descartable con su volumen mediante `docker rm -fv "$PRUEBA"`. Repetí el ensayo periódicamente y tras cambios de esquema o de claves.

## 7. Actualizar con git pull

1. En la VPS entrá a `/opt/glg` como `deploy` y cargá los atajos del paso 3. En desarrollo o CI verificá el SHA a liberar con las pruebas de backend y frontend del [README](../README.md). Revisá en la VPS qué cambios trae la rama.

   ```bash
   cd /opt/glg
   git status --short --branch
   git branch -vv
   git fetch origin
   git log --oneline HEAD..@{upstream}
   git diff --stat HEAD..@{upstream}
   git rev-parse HEAD
   app images
   ```

   Confirmá que la rama y su upstream sean los previstos y que el checkout esté limpio. Anotá el SHA actual y el SHA aprobado para la nueva versión. Revisá migraciones, variables, Dockerfiles y cambios en `deploy/`. Guardá los IDs o etiquetas de las imágenes previas. Para una actualización con escrituras incompatibles, poné Nginx en mantenimiento y drená o detené los procesos que escriben antes de respaldar.

2. Corré `sudo systemctl start glg-backup.service` y verificá recepción y recuperación. En una base con usuarios reales, si la entrega atraviesa cambios de autenticación o MFA, seguí también el [procedimiento de corte y retorno compatible](OPERACION_MFA.md). Evitá solapar el dump con Flyway.
3. Actualizá el checkout y compará el SHA resultante con el que probaste. Si difiere, detenete antes del build. `--ff-only` detiene el pull si la historia local diverge.

   ```bash
   git pull --ff-only
   git rev-parse HEAD
   db config -q
   app config -q
   app build
   db up -d --wait --wait-timeout 240
   app up -d --wait --wait-timeout 240
   db ps
   app ps
   ```

   El build puede completarse mientras atiende la versión anterior. El `up` recrea los servicios que cambiaron y puede causar un corte breve. MySQL tiene su propio proyecto y volumen. Planificá aparte la actualización de su imagen y la de las imágenes base, registrando versiones o digests. Si cambiaron el script instalado o las rutas de Nginx, revisá el diff y reinstalá esos archivos como en los pasos 4 y 5. Para cambios de unidades repetí `systemctl daemon-reload`.
4. Repetí las comprobaciones HTTPS del paso 4, consultá los logs y registrá SHA, fecha y resultado. Reabrí tráfico después del smoke. Si falla **el build**, corregí antes del `up`. Si falla **después de Flyway**, mantené el sitio en mantenimiento y determiná qué migraciones se aplicaron. Volvé a construir o desplegar la pareja frontend/backend anterior solo si es compatible con el esquema y la autenticación vigentes. Si no hay una pareja compatible, corregí hacia adelante. Restaurar datos sobre producción exige evaluar escrituras perdidas, sesiones y cambios de MFA desde la copia.

## 8. Requisitos de seguridad de la VPS

- [ ] **Acceso de emergencia probado.** MFA en proveedor, repositorio, DNS, AWS y casilla de backups. Códigos de recuperación y clave privada del backup guardados fuera de la VPS.
- [ ] **Administración identificable.** Cuentas individuales, claves SSH, root remoto y contraseñas SSH deshabilitados, sudo y grupo Docker limitados a operadores de confianza.
- [ ] **Superficie pública comprobada.** SSH restringido a IP/VPN, 80 para redirección/renovación y 443 para la tienda. Revisá `sudo ss -lntp`, `docker ps --format 'table {{.Names}}\t{{.Ports}}'` y acceso real desde otra red. Docker puede publicar puertos por fuera de las reglas habituales de UFW. Conservá los bindings `127.0.0.1`, la red interna de MySQL y el firewall del proveedor. [Docker y firewalls](https://docs.docker.com/engine/network/packet-filtering-firewalls/)
- [ ] **Parches y reinicio.** Habilitá actualizaciones de seguridad del SO, planificá reinicios y renovación de imágenes. Ensayá un reinicio controlado y verificá los tres contenedores, HTTPS y ambos timers; una política de reinicio por sí sola no prueba el orden de arranque.
- [ ] **HTTPS y autenticación.** Certificado renovable, cookies seguras, aplicación y API con el mismo dominio, CSRF activo, MFA habilitado para administradores y recepción real de correos comprobada.
- [ ] **Secretos y datos.** Archivos privados fuera de Git, credenciales distintas por servicio, permisos mínimos en S3 y SMTP, bootstrap deshabilitado después del alta. Evitá registrar cuerpos, tokens o cadenas de consulta y compartir salidas completas de `docker inspect` o `compose config`.
- [ ] **Monitoreo y recuperación.** Alertas por disco, RAM, contenedores caídos, errores HTTP, expiración TLS y backups faltantes. Configurá rotación de logs de Docker/Nginx. Verificá el adjunto fuera de la VPS, la restauración y la disponibilidad de los objetos del catálogo. Registrá quién responde ante una alerta y cuánto demoró el último ensayo.
