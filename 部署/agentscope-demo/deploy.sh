#!/usr/bin/env bash
set -Eeuo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

usage() {
  cat <<'USAGE'
用法：./deploy.sh [命令] [服务名]

  up        构建应用镜像并启动前后端（不会安装基础服务或构建 PAG）
  rebuild   仅重新构建 back-service、views，然后更新容器
  start     启动已创建的容器
  stop      停止容器，保留数据
  restart   重启容器
  down      删除容器和网络，保留命名卷
  ps        查看服务状态
  logs      查看日志，可指定服务名，例如 ./deploy.sh logs back-service
USAGE
}

if [[ ! -f .env ]]; then
  printf '缺少 .env，请先配置部署参数。\n' >&2
  exit 1
fi

if ! command -v docker >/dev/null 2>&1; then
  printf '未找到 docker，请先安装 Docker 与 Compose 插件。\n' >&2
  exit 1
fi
if ! docker compose version >/dev/null 2>&1; then
  printf '当前 Docker 不支持 docker compose，请安装 Compose v2。\n' >&2
  exit 1
fi

set -a
# shellcheck disable=SC1091
source .env
set +a

validate_artifacts() {
  if ! compgen -G 'back-service/target/*.jar' >/dev/null; then
    printf '缺少后端 jar：back-service/target/*.jar\n' >&2
    exit 1
  fi
  if [[ ! -f views/dist/index.html ]]; then
    printf '缺少前端产物：views/dist/index.html\n' >&2
    exit 1
  fi
  if [[ -z "${PAG_IMAGE:-}" ]]; then
    printf '请在 .env 中配置已构建的 PAG_IMAGE。\n' >&2
    exit 1
  fi
}

print_access_info() {
  printf '\n服务已启动：\n'
  printf '  应用入口：http://%s:%s\n' "${APP_PUBLIC_HOST:-localhost}" "${WEB_HOST_PORT:-8080}"
  printf '  查看状态：./deploy.sh ps\n'
  printf '  查看日志：./deploy.sh logs back-service\n'
}

command_name="${1:-up}"
case "$command_name" in
  up)
    validate_artifacts
    docker compose up -d --build
    print_access_info
    ;;
  rebuild)
    validate_artifacts
    docker compose build back-service views
    docker compose up -d
    print_access_info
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
  help|-h|--help)
    usage
    ;;
  *)
    printf '未知命令：%s\n' "$command_name" >&2
    usage >&2
    exit 1
    ;;
esac
