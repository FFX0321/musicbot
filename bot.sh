#!/usr/bin/env bash
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DIR"

JAR="build/libs/musicbot.jar"
PIDFILE=".musicbot.pid"
LEGACY_PIDFILE2=".musicbot2.pid"
LOGFILE="musicbot.log"

need_env() {
  if [ ! -f "$DIR/.env" ]; then
    echo "[ERR] $DIR/.env 파일이 없습니다."
    echo "      예) echo 'DISCORD_TOKEN=토큰' > .env"
    exit 1
  fi
}

is_running_file() {
  local pidfile="$1"
  if [ -f "$pidfile" ]; then
    local pid
    pid="$(cat "$pidfile" || true)"
    if [ -n "${pid:-}" ] && kill -0 "$pid" 2>/dev/null; then
      return 0
    fi
  fi
  return 1
}

build() {
  echo "[BOT] build: ./gradlew clean shadowJar"
  ./gradlew clean shadowJar
  echo "[BOT] build done: $JAR"
}

run_fg() {
  need_env
  if [ ! -f "$JAR" ]; then
    echo "[BOT] jar not found -> building..."
    build
  fi
  echo "[BOT] run (foreground): java -jar $JAR"
  exec java -jar "$JAR"
}

start_one() {
  local name="$1"
  local pidfile="$2"
  local logfile="$3"
  shift 3
  if is_running_file "$pidfile"; then
    echo "[BOT] $name already running (pid=$(cat "$pidfile"))"
    return 0
  fi
  echo "[BOT] start $name (background). log => $logfile"
  nohup env "$@" java -jar "$JAR" > "$logfile" 2>&1 &
  echo $! > "$pidfile"
  echo "[BOT] $name started pid=$(cat "$pidfile")"
}

stop_one() {
  local name="$1"
  local pidfile="$2"
  if is_running_file "$pidfile"; then
    local pid
    pid="$(cat "$pidfile")"
    echo "[BOT] stopping $name pid=$pid"
    kill "$pid" || true
    sleep 1
    if kill -0 "$pid" 2>/dev/null; then
      echo "[BOT] force kill $name pid=$pid"
      kill -9 "$pid" || true
    fi
    rm -f "$pidfile"
    echo "[BOT] $name stopped"
  else
    echo "[BOT] $name not running"
    rm -f "$pidfile" 2>/dev/null || true
  fi
}

start_bg() {
  need_env
  if [ ! -f "$JAR" ]; then
    echo "[BOT] jar not found -> building..."
    build
  fi
  start_one "musicbot" "$PIDFILE" "$LOGFILE"
}

stop() {
  stop_one "legacy musicbot2" "$LEGACY_PIDFILE2"
  stop_one "musicbot" "$PIDFILE"
}

status() {
  if is_running_file "$PIDFILE"; then
    echo "[BOT] musicbot running pid=$(cat "$PIDFILE") dashboard=9080"
  else
    echo "[BOT] musicbot not running"
  fi
}

logs() {
  if [ ! -f "$LOGFILE" ]; then
    echo "[BOT] no log file: $LOGFILE"
    exit 0
  fi
  tail -n 200 -f "$LOGFILE"
}

case "${1:-}" in
  build) build ;;
  run) run_fg ;;
  start) start_bg ;;
  stop) stop ;;
  restart) stop; start_bg ;;
  status) status ;;
  logs) logs ;;
  *)
    echo "Usage: $0 {build|run|start|stop|restart|status|logs}"
    echo "  build   : ./gradlew clean shadowJar"
    echo "  run     : foreground 실행"
    echo "  start   : background 실행(nohup), log=musicbot.log"
    echo "  stop    : PID로 중지"
    echo "  restart : stop 후 start"
    echo "  status  : 실행 여부"
    echo "  logs    : 로그 tail -f"
    exit 1
    ;;
esac
