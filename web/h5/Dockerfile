# syntax=docker/dockerfile:1
# H5 移动端（Vue 3 + Vite 静态资源，Nginx 托管并反向代理 /api 与 /uploads 到 backend:3000）
FROM node:20-alpine AS build
WORKDIR /app
COPY package*.json ./
RUN if [ -f package-lock.json ]; then npm ci; else npm install; fi
COPY . .
RUN npm run build

FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
