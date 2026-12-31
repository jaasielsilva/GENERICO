# syntax=docker/dockerfile:1
FROM node:26-alpine AS build
WORKDIR /build
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npx ng build --configuration production

# nginx sem root (usuario 101, porta 8080): uma falha no nginx nao vira root no conteiner.
FROM nginxinc/nginx-unprivileged:1.31-alpine
USER root
# Aplica correcoes de seguranca do Alpine publicadas depois da imagem base.
RUN apk upgrade --no-cache
COPY nginx/default.conf /etc/nginx/conf.d/default.conf
COPY nginx/security-headers.conf nginx/locations.conf /etc/nginx/snippets/
COPY --from=build /build/dist/frontend/browser /usr/share/nginx/html
USER 101
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=3s --retries=3 CMD wget -q -O /dev/null http://127.0.0.1:8080/healthz || exit 1
