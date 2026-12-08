# Guía de despliegue en la nube / servidor (NEXUM)

El proyecto ya está configurado para ejecutarse fuera de `127.0.0.1` mediante variables de entorno, Docker y Nginx.

---

## Opción 1: Despliegue completo con Docker Compose (VPS, Coolify, Dokploy, servidor Linux)

Es la opción más rápida porque levanta **PostgreSQL 18** (restaurando automáticamente la base de datos), el **backend Java 21** y el **frontend Angular + Nginx**.

### Pasos en el servidor

1. Sube la carpeta `NEXUM_SEGUNDO AVANCE` al servidor (por `scp`, SFTP o un repositorio Git privado).
   > **Nota sobre archivos subidos**: si subes por Git, la carpeta `NEXUM-backend/uploads/` está ignorada para no subir binarios pesados. Si quieres conservar los videos y avatares de ejemplo del ZIP, copia manualmente `NEXUM-backend/uploads/` al servidor en esa misma ruta.
2. Crea el archivo `.env` a partir de la plantilla:
   ```bash
   cp .env.example .env
   ```
3. Edita `.env` y define al menos:
   - `DB_PASSWORD` (contraseña segura para PostgreSQL)
   - `JWT_SECRET` (clave Base64 de 32 bytes; puedes generarla con `openssl rand -base64 32`)
   - `FRONTEND_URL` y `CORS_ALLOWED_ORIGINS` con tu dominio o IP pública (ej. `https://nexum.tudominio.com` o `http://TU_IP`)
   - `GEMINI_API_KEY` y `SMTP_*` si usarás IA y envío de correos.
4. Construye y arranca los servicios:
   ```bash
   docker compose up -d --build
   ```
5. Comprueba el estado:
   ```bash
   docker compose ps
   docker compose logs -f backend
   ```
   - La primera vez que arranca `db`, el script `base-datos/docker-init/01-restore-nexum.sh` restaura `base-datos/nexum_bd_actual.dump` automáticamente.
   - Abre `http://TU_IP` (o tu dominio si colocas HTTPS con Nginx/Caddy/Cloudflare delante).

---

## Opción 2: Plataforma PaaS (Railway / Render)

Si prefieres no administrar un VPS:

### 1. Base de datos (PostgreSQL 18)
- Crea un servicio **PostgreSQL 18** en Railway, Render o Neon/Supabase (asegúrate de que sea versión **18**, ya que `nexum_bd_actual.dump` fue generado con `pg_dump 18.4`).
- Desde tu PC, restaura el respaldo usando la URL pública de conexión que te dé la plataforma:
  ```powershell
  & "C:\Program Files\PostgreSQL\18\bin\pg_restore.exe" --no-owner --no-privileges -d "postgresql://USUARIO:PASSWORD@HOST:PUERTO/BASE" "base-datos\nexum_bd_actual.dump"
  ```

### 2. Backend (`NEXUM-backend/Dockerfile`)
- Crea un Web Service apuntando al directorio `NEXUM-backend` usando su `Dockerfile`.
- Health check path: `/api/salud`
- Configura estas variables de entorno:
  - `SERVER_ADDRESS=0.0.0.0`
  - `DB_URL=jdbc:postgresql://HOST:PUERTO/BASE?sslmode=require` (ajusta `sslmode` según tu proveedor)
  - `DB_USER=<usuario>`
  - `DB_PASSWORD=<password>`
  - `JWT_SECRET=<clave_base64>`
  - `CORS_ALLOWED_ORIGINS=https://tu-frontend.com`
  - `FRONTEND_URL=https://tu-frontend.com`
  - `GEMINI_API_KEY=<tu_api_key>` (opcional)
  - `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_FROM` (para correos)
- **Importante sobre `uploads/`**: en Railway/Render los discos de contenedores son efímeros; monta un **Persistent Volume** en `/app/uploads` para no perder videos, portadas ni avatares al redesplegar.

### 3. Frontend (`NEXUM-frontend/Dockerfile`)
- Crea un segundo servicio apuntando a `NEXUM-frontend` usando su `Dockerfile`.
- Configura las variables de entorno del contenedor Nginx:
  - `BACKEND_URL=https://tu-backend.onrender.com` (sin barra final; Nginx reenviará `/api/` hacia esa URL)
  - `NGINX_PORT=80` (en Render/Railway, si te inyectan `PORT`, puedes definir `NGINX_PORT=$PORT` o usar el puerto estándar según la plataforma).
  > Si despliegas el frontend en **Vercel/Netlify** sin Docker, configura un rewrite de `/api/:path*` hacia `https://tu-backend.../api/:path*` para mantener `apiUrl: '/api'`.

---

## Opción 3: Despliegue 100% GRATUITO (Neon + Render + Vercel)

Esta combinación **no caduca a los 30 días** (a diferencia de la BD gratuita de Render) y **no requiere tarjeta**:

### 1. Base de datos gratis permanente en **Neon** (PostgreSQL 18)
1. Crea una cuenta en [neon.tech](https://neon.tech) y crea un proyecto con **PostgreSQL 18**.
2. Copia la cadena de conexión **Connection string** (empieza por `postgresql://...`).
3. Restaura `base-datos/nexum_bd_actual.dump` desde PowerShell en tu PC:
   ```powershell
   & "C:\Program Files\PostgreSQL\18\bin\pg_restore.exe" --no-owner --no-privileges -d "TU_CONNECTION_STRING_DE_NEON" "base-datos\nexum_bd_actual.dump"
   ```
   *(Es normal ver alguna advertencia menor de `pg_restore`; comprueba que no dé errores fatales).*

### 2. Backend gratis en **Render** (Web Service Docker, 512 MB RAM)
> El `NEXUM-backend/Dockerfile` ya incluye `JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65.0 -XX:+UseSerialGC"` para no quedarse sin memoria en los 512 MB del plan gratuito.
1. Sube la carpeta `NEXUM_SEGUNDO AVANCE` a un repositorio en **GitHub** (el `.gitignore` ya protege `.local/` y `.env`).
2. En [render.com](https://render.com) → **New → Web Service**, conecta tu repositorio:
   - **Root Directory**: `NEXUM-backend`
   - **Language / Runtime**: `Docker`
   - **Instance Type**: `Free`
   - **Health Check Path**: `/api/salud`
3. Añade las variables de entorno:
   - `SERVER_ADDRESS=0.0.0.0`
   - `DB_URL=jdbc:postgresql://<HOST_NEON>/<DB_NEON>?sslmode=require`
   - `DB_USER=<USUARIO_NEON>`
   - `DB_PASSWORD=<PASSWORD_NEON>`
   - `JWT_SECRET=<clave Base64 de 32 bytes>`
   - `CORS_ALLOWED_ORIGINS=https://tu-app.vercel.app`
   - `FRONTEND_URL=https://tu-app.vercel.app`
   - `GEMINI_API_KEY=<tu_api_key>` *(opcional)*
   - `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_FROM` *(para envío de correos)*
4. Despliega y comprueba `https://tu-backend.onrender.com/api/salud` (tras 15 min sin uso, el plan gratuito duerme y tarda ~50 s en responder la primera petición).

### 3. Frontend gratis en **Vercel** (Angular SPA sin cold start)
1. En `NEXUM-frontend/`, crea un archivo `vercel.json` con la URL real de tu backend en Render:
   ```json
   {
     "rewrites": [
       { "source": "/api/:path*", "destination": "https://tu-backend.onrender.com/api/:path*" },
       { "source": "/(.*)", "destination": "/index.html" }
     ]
   }
   ```
2. En [vercel.com](https://vercel.com) → **Add New Project**, importa tu repositorio de GitHub:
   - **Root Directory**: `NEXUM-frontend`
   - **Framework Preset**: `Angular`
   - **Build Command**: `npm run build`
   - **Output Directory**: `dist/nexum-frontend/browser`
3. Despliega y actualiza `CORS_ALLOWED_ORIGINS` y `FRONTEND_URL` en Render con la URL final `https://...vercel.app` que te dé Vercel.

