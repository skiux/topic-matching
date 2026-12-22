# Nginx with the built frontend. The build context is the repository root, because the image also
# contains deploy/nginx.conf; this way "docker compose up --build" applies changes of both.
FROM node:24.24.0-trixie-slim AS build
WORKDIR /build

# The dependencies get a layer of their own
COPY frontend/package.json frontend/package-lock.json frontend/.npmrc ./
RUN npm ci

# CI runs the checks and tests
COPY frontend/ ./
RUN npm run build-only

FROM nginx:1.30.9-trixie
COPY deploy/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /build/dist/ /usr/share/nginx/html/

# The certificate may be self-signed
HEALTHCHECK --start-period=30s CMD ["curl", "-fsS", "--insecure", "--output", "/dev/null", "https://localhost/"]
