#!/usr/bin/env bash
set -Eeuo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

usage() {
  cat <<'USAGE'
可选基础服务：MySQL、Redis、Milvus、RustFS（不包含 MinIO）

用法：./deploy.sh [up|start|stop|restart|down|ps|logs|tools]
  up      单独启动基础服务
  tools   额外启动 Attu
  down    删除基础服务容器，保留数据卷
USAGE
}

if ! command -v docker >/dev/null 2>&1; then
  printf '未找到 docker，请先安装 Docker 与 Compose 插件。\n' >&2
  exit 1
fi
if ! docker compose version >/dev/null 2>&1; then
  printf '当前 Docker 不支持 docker compose，请安装 Compose v2。\n' >&2
  exit 1
fi

case "${1:-up}" in
  up)
    docker compose up -d
    ;;
  start)
    docker compose start
    ;;
  stop)
    docker compose stop
    ;;
  restart)
    docker compose restart
    ;;
  down)
    docker compose down
    ;;
  ps)
    docker compose ps
    ;;
  logs)
    if [[ -n "${2:-}" ]]; then
      docker compose logs -f --tail=200 "$2"
    else
      docker compose logs -f --tail=200
    fi
    ;;
  tools)
    docker compose --profile tools up -d attu
    ;;
  help|-h|--help)
    usage
    ;;
  *)
    printf '未知命令：%s\n' "$1" >&2
    usage >&2
    exit 1
    ;;
esac
