#!/usr/bin/env bash
# WorkMap 一体化构建：先构建前端到 backend/src/main/resources/static，再打包单 JAR。
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

echo "==> [1/2] 构建前端"
cd "$ROOT/frontend"
npm install --no-audit --no-fund
npm run build

echo "==> [2/2] 打包后端（含前端静态资源）"
cd "$ROOT/backend"
# 如本机已配置可用的 Maven 镜像，可移除 -s 使用默认配置
mvn -s "$ROOT/maven-settings.xml" clean package -DskipTests

echo
echo "构建完成：$ROOT/backend/target/workmap.jar"
echo "运行：cd 任意部署目录 && java -Xms64m -Xmx256m -jar /path/to/workmap.jar"