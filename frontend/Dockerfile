# Frontend FormaAI: build con Node, servito da Caddy (HTTPS automatico) che inoltra /api al backend.
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build && test -z "$(find dist -name '*.map')"

FROM caddy:2.8.4-alpine
COPY --from=build /app/dist /srv
