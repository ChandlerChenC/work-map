#!/usr/bin/env bash
# 前台启动 WorkMap（生产环境请使用 systemd 托管）
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
mkdir -p "$ROOT/data"
exec java -Xms64m -Xmx256m -jar "$ROOT/backend/target/workmap.jar"