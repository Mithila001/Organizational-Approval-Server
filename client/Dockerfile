FROM node:22-alpine AS build
WORKDIR /build
COPY package.json package-lock.json ./
ARG OAS_REFRESH_DEPENDENCIES=false
RUN --mount=type=cache,id=oas-npm,target=/root/.npm,sharing=locked \
    if [ "$OAS_REFRESH_DEPENDENCIES" = true ]; then npm cache clean --force; fi \
    && npm ci --prefer-offline
COPY index.html vite.config.ts tsconfig*.json ./
COPY src src
RUN npm run build -- --mode prod

FROM nginx:alpine
COPY nginx.oas.conf /etc/nginx/conf.d/default.conf
COPY --from=build /build/dist /usr/share/nginx/html
