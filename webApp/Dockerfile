# 运行镜像：仅复制本地 ./build.sh 生成的 Web Release 静态文件
FROM nginx:alpine

COPY build/tasks/_webApp_buildWasmJsAppWasmJsRelease /usr/share/nginx/html

EXPOSE 80
