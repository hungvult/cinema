FROM node:26-alpine AS build
WORKDIR /build
COPY package.json pnpm-lock.yaml ./
# package.json holds the pnpm version, such as pnpm@1.2.3.
RUN npm install --global --allow-scripts=pnpm "$(node -p "require('./package.json').packageManager")" \
    && pnpm install --frozen-lockfile
COPY . .
RUN pnpm build

FROM nginxinc/nginx-unprivileged:1.30-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /build/dist /usr/share/nginx/html
EXPOSE 8080
HEALTHCHECK --interval=5s --timeout=3s --start-period=10s --retries=6 \
    CMD wget -q -O /dev/null http://127.0.0.1:8080/
