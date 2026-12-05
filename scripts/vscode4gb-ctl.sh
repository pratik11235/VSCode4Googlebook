#!/usr/bin/env bash
# VSCode4Googlebook — Server & Local SSH Control Helper
# Installed to ~/.local/bin/vscode4gb-ctl by setup-openvscode.sh.
# Used both manually and programmatically over the local SSH control channel.
set -euo pipefail

CONFIG_FILE="${CONFIG_FILE:-$HOME/.config/vscode4googlebook/config.env}"

if [[ ! -f "$CONFIG_FILE" ]]; then
  echo "[vscode4gb-ctl] Config not found at $CONFIG_FILE. Run setup-openvscode.sh first." >&2
  exit 1
fi

# shellcheck disable=SC1090
source "$CONFIG_FILE"

mkdir -p "$CACHE_DIR"

SERVER_PID_FILE="$CACHE_DIR/openvscode.pid"
SERVER_LOG_FILE="$CACHE_DIR/openvscode.log"
SSHD_PID_FILE="$CACHE_DIR/sshd.pid"
SSHD_LOG_FILE="$CACHE_DIR/sshd.log"

has_systemd_user() {
  command -v systemctl >/dev/null 2>&1 \
    && systemctl --user show-environment >/dev/null 2>&1 \
    && [[ -f "$HOME/.config/systemd/user/vscode4googlebook-server.service" ]]
}

is_pid_running() {
  local pid_file="$1"
  [[ -f "$pid_file" ]] || return 1
  local pid
  pid="$(cat "$pid_file" 2>/dev/null || true)"
  [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null
}

start_server() {
  if has_systemd_user; then
    systemctl --user start vscode4googlebook-server.service
    if [[ "${ENABLE_SSH:-0}" -eq 1 ]]; then
      systemctl --user start vscode4googlebook-sshd.service || true
    fi
    return
  fi

  if ! is_pid_running "$SERVER_PID_FILE"; then
    if [[ "${SERVER_BACKEND:-openvscode}" == "code-serve-web" ]]; then
      nohup "${CURRENT_LINK}/code" serve-web \
        --host 0.0.0.0 \
        --port "${VSCODE_PORT}" \
        --connection-token "${VSCODE_TOKEN}" \
        --accept-server-license-terms \
        >"$SERVER_LOG_FILE" 2>&1 &
    else
      nohup "${CURRENT_LINK}/bin/openvscode-server" \
        --host 0.0.0.0 \
        --port "${VSCODE_PORT}" \
        --connection-token "${VSCODE_TOKEN}" \
        --default-folder "${WORKSPACE_DIR}" \
        >"$SERVER_LOG_FILE" 2>&1 &
    fi
    echo $! >"$SERVER_PID_FILE"
  fi

  if [[ "${ENABLE_SSH:-0}" -eq 1 && -n "${SSHD_BIN:-}" && -f "${CONFIG_DIR}/ssh/sshd_config" ]]; then
    if ! is_pid_running "$SSHD_PID_FILE"; then
      nohup "${SSHD_BIN}" -D -f "${CONFIG_DIR}/ssh/sshd_config" \
        >"$SSHD_LOG_FILE" 2>&1 &
      echo $! >"$SSHD_PID_FILE"
    fi
  fi
}

stop_server() {
  if has_systemd_user; then
    systemctl --user stop vscode4googlebook-server.service || true
    systemctl --user stop vscode4googlebook-sshd.service || true
    return
  fi

  for pf in "$SERVER_PID_FILE" "$SSHD_PID_FILE"; do
    if is_pid_running "$pf"; then
      kill "$(cat "$pf")" 2>/dev/null || true
    fi
    rm -f "$pf"
  done
}

check_http_health() {
  if command -v curl >/dev/null 2>&1; then
    curl -fsS --max-time 2 "http://127.0.0.1:${VSCODE_PORT}/?tkn=${VSCODE_TOKEN}" >/dev/null 2>&1 && echo "healthy" || echo "unreachable"
  else
    echo "unknown"
  fi
}

server_running() {
  if has_systemd_user; then
    systemctl --user is-active --quiet vscode4googlebook-server.service && echo "running" || echo "stopped"
  else
    is_pid_running "$SERVER_PID_FILE" && echo "running" || echo "stopped"
  fi
}

sshd_running() {
  if [[ "${ENABLE_SSH:-0}" -ne 1 ]]; then
    echo "disabled"
  elif has_systemd_user; then
    systemctl --user is-active --quiet vscode4googlebook-sshd.service && echo "running" || echo "stopped"
  else
    is_pid_running "$SSHD_PID_FILE" && echo "running" || echo "stopped"
  fi
}

print_status() {
  local json_mode="${1:-0}"
  local srv_state ssh_state health
  srv_state="$(server_running)"
  ssh_state="$(sshd_running)"
  health="$(check_http_health)"

  if [[ "$json_mode" -eq 1 ]]; then
    printf '{"server":"%s","health":"%s","port":%s,"ssh":"%s","sshPort":%s,"version":"%s","workspace":"%s"}\n' \
      "$srv_state" "$health" "$VSCODE_PORT" "$ssh_state" "$SSH_PORT" "${OPENVSCODE_VERSION:-unknown}" "$WORKSPACE_DIR"
  else
    echo "OpenVSCode Server : $srv_state (health: $health, port: 127.0.0.1:$VSCODE_PORT)"
    echo "SSH Control       : $ssh_state (port: 127.0.0.1:$SSH_PORT)"
    echo "Version           : ${OPENVSCODE_VERSION:-unknown}"
    echo "Workspace         : $WORKSPACE_DIR"
  fi
}

case "${1:-status}" in
  start)
    start_server
    print_status 0
    ;;
  stop)
    stop_server
    print_status 0
    ;;
  restart)
    stop_server
    sleep 1
    start_server
    print_status 0
    ;;
  status)
    if [[ "${2:-}" == "--json" ]]; then
      print_status 1
    else
      print_status 0
    fi
    ;;
  url)
    echo "http://127.0.0.1:${VSCODE_PORT}/?tkn=${VSCODE_TOKEN}"
    ;;
  logs)
    if has_systemd_user; then
      journalctl --user -u vscode4googlebook-server.service -n 100 --no-pager
    elif [[ -f "$SERVER_LOG_FILE" ]]; then
      tail -n 100 "$SERVER_LOG_FILE"
    else
      echo "No log file found yet."
    fi
    ;;
  *)
    echo "Usage: vscode4gb-ctl {start|stop|restart|status [--json]|url|logs}" >&2
    exit 1
    ;;
esac
