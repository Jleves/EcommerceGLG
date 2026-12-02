#!/bin/bash
set -euo pipefail
umask 077
cd /opt/glg
dest=${STATE_DIRECTORY:?Ejecutar mediante glg-backup.service}
stamp=$(date -u +%Y%m%dT%H%M%SZ)
file="$dest/glg-$stamp.sql.gz.age"
tmp=$(mktemp "$dest/.dump.XXXXXXXX")
trap 'rm -f -- "$tmp"' EXIT

# La contraseña del usuario de la aplicación ya está en el contenedor MySQL.
docker compose --env-file deploy/docker.db.env -f deploy/compose.db.yml \
    -f deploy/vps/compose.db.yml exec -T mysql sh -ec \
    'MYSQL_PWD="$MYSQL_PASSWORD" exec mysqldump --protocol=TCP -h127.0.0.1 -u"$MYSQL_USER" --single-transaction --quick --no-tablespaces --set-gtid-purged=OFF --hex-blob --triggers "$MYSQL_DATABASE"' \
    | gzip -c | age -r "${AGE_RECIPIENT:?}" > "$tmp"
mv -- "$tmp" "$file"

python3 - "$file" <<'PY'
import os
import smtplib
import ssl
import sys
from datetime import datetime, timezone
from email.message import EmailMessage
from email.policy import SMTP
from email.utils import format_datetime, make_msgid
from pathlib import Path

archive = Path(sys.argv[1])
env = os.environ
limit = int(env["MAX_MESSAGE_BYTES"])
if archive.stat().st_size > limit:
    sys.exit("El adjunto supera el límite. La copia cifrada queda en la VPS.")
message = EmailMessage(policy=SMTP)
message["From"] = env["BACKUP_FROM"]
message["To"] = env["BACKUP_TO"]
message["Date"] = format_datetime(datetime.now(timezone.utc))
message["Message-ID"] = make_msgid()
message["Subject"] = f"GLG Corralón | Backup MySQL | {archive.name}"
message.set_content("Copia cifrada de MySQL. La fecha del archivo está en UTC.")
message.add_attachment(archive.read_bytes(), maintype="application",
                       subtype="octet-stream", filename=archive.name)
wire = message.as_bytes()
if len(wire) > limit:
    sys.exit("El mensaje MIME supera el límite. La copia cifrada queda en la VPS.")
with smtplib.SMTP(env["BACKUP_SMTP_HOST"], int(env["BACKUP_SMTP_PORT"]), timeout=60) as smtp:
    smtp.starttls(context=ssl.create_default_context())
    smtp.login(env["BACKUP_SMTP_USER"], env["BACKUP_SMTP_PASSWORD"])
    smtp.sendmail(env["BACKUP_FROM"], [env["BACKUP_TO"]], wire)
PY

# Rotar únicamente después de que el servidor SMTP acepte el mensaje.
find "$dest" -maxdepth 1 -type f -name 'glg-*.sql.gz.age' -mmin +10080 -delete
printf 'SMTP aceptó %s\n' "$(basename "$file")"
