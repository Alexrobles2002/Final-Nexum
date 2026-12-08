#!/bin/sh
set -e

DUMP_FILE="/backups/nexum_bd_actual.dump"
if [ -f "$DUMP_FILE" ]; then
  echo "Restaurando base de datos NEXUM desde $DUMP_FILE..."
  pg_restore --no-owner --no-privileges -U "$POSTGRES_USER" -d "$POSTGRES_DB" "$DUMP_FILE" || true
  psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT count(*) AS usuarios_restaurados FROM public.usuario;"
  echo "Restauracion completada."
else
  echo "No se encontro $DUMP_FILE; se omite la restauracion automatica."
fi