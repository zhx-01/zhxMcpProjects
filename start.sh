#!/usr/bin/env bash
# macOS / Linux，在同一终端中启动三个进程。退出时只停止本次启动的服务。
set -euo pipefail
cd "$(dirname "$0")"
if [[ "${USE_DEEPSEEK:-false}" == true && -z "${DEEPSEEK_API_KEY:-}" ]]; then
  echo "请先设置 DEEPSEEK_API_KEY，或取消 USE_DEEPSEEK 使用直连模式。" >&2
  exit 1
fi
for port in 8090 8091 8092; do
  if (echo >/dev/tcp/127.0.0.1/"$port") 2>/dev/null; then
    echo "端口 $port 已占用，请先停止旧服务。" >&2; exit 1
  fi
done
sh ./mvnw -B -ntp package
mkdir -p .run
pids=()
cleanup() {
  trap - EXIT INT TERM
  for pid in "${pids[@]}"; do kill "$pid" 2>/dev/null || true; done
  wait || true
}
trap cleanup EXIT
trap 'exit 0' INT TERM
launch() {
  local app=$1
  cp "$app/target/$app.jar" ".run/$app.jar"
  java -jar ".run/$app.jar" >".run/$app.log" 2>&1 &
  local pid=$!
  pids+=("$pid")
  for ((i=0; i<120; i++)); do
    if grep -q 'Tomcat started on port' ".run/$app.log"; then return; fi
    if ! kill -0 "$pid" 2>/dev/null; then break; fi
    sleep 0.5
  done
  tail -35 ".run/$app.log" >&2
  exit 1
}
launch ticket-mcp-server
launch itdesk-mcp-client
launch office-mcp-client
echo "服务台 http://127.0.0.1:8091/    办公助手 http://127.0.0.1:8092/"
echo "演示账号 alice / demo-alice 或 bob / demo-bob。保持终端运行，按 Ctrl+C 停止。"
while :; do
  for pid in "${pids[@]}"; do
    if ! kill -0 "$pid" 2>/dev/null; then echo "服务退出，请查看 .run 下的日志。"; exit 1; fi
  done
  sleep 2
done
