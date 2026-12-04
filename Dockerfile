# 前端镜像：node 构建 → nginx 托管静态文件并反代 /api
FROM node:22-alpine AS build
WORKDIR /app

# 先装依赖，利用层缓存
COPY package*.json ./
RUN npm ci

COPY . .
# 构建时注入后端地址时必须走同源 /api（nginx 反代），因此不设置 VITE_API_BASE_URL
RUN npm run build

FROM nginx:1.27-alpine
COPY deploy/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
HEALTHCHECK --interval=30s --timeout=3s CMD wget -q -O /dev/null http://127.0.0.1/ || exit 1
