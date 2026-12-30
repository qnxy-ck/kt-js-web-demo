#!/bin/sh
# 本地构建部署产物：
#   1. backend 可执行 fat jar（package 默认就是 release 变体）
#   2. webApp Release 静态文件
# Docker 镜像只负责复制这些本地产物，不在容器内执行 Kotlin 构建。
set -e
cd "$(dirname "$0")"

BACKEND_JAR="build/tasks/_backend_executableJarJvm/backend-jvm-executable.jar"
WEB_DIR="build/tasks/_webApp_buildWasmJsAppWasmJsRelease"

echo "==> 构建 backend 可执行 jar"
./kotlin package -m backend -f executable-jar

echo "==> 构建 webApp Release 静态文件"
./kotlin build -m webApp -v release

if [ ! -f "$BACKEND_JAR" ]; then
  echo "未找到后端可执行 jar: $BACKEND_JAR" >&2
  exit 1
fi
if [ ! -f "$WEB_DIR/index.html" ]; then
  echo "未找到 Web 构建产物: $WEB_DIR" >&2
  exit 1
fi

echo "构建完成："
echo "  后端 jar: $BACKEND_JAR"
echo "  Web 目录: $WEB_DIR"
echo "接下来可执行：docker compose up -d --build"
