FROM node:22-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

COPY . .
RUN npm run build

FROM nginx:alpine

ENV NGINX_PORT=80
ENV BACKEND_URL=http://backend:8086

COPY --from=build /app/dist/nexum-frontend/browser /usr/share/nginx/html
COPY nginx.conf.template /etc/nginx/templates/default.conf.template

EXPOSE 80

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD sh -c 'wget -q --spider "http://127.0.0.1:${NGINX_PORT:-80}/" || exit 1'
