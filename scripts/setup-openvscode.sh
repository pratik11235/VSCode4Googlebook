#!/usr/bin/env bash
# VSCode4Googlebook — Phase 1 Bootstrap Script
# Installs and configures OpenVSCode Server + an optional user-scoped local SSH
# control channel inside the Android Terminal Linux VM (or remote Linux hosts).
set -euo pipefail

# Defaults (kept on fast VM-local ext4 $HOME, never slow FUSE /storage)
SERVER_BACKEND="${SERVER_BACKEND:-openvscode}"
VSCODE_PORT="${VSCODE_PORT:-3000}"
SSH_PORT="${SSH_PORT:-2222}"
VSCODE_TOKEN="${VSCODE_TOKEN:-}"
SSH_PUBKEY="${SSH_PUBKEY:-}"
OPENVSCODE_VERSION="${OPENVSCODE_VERSION:-latest}"
INSTALL_ROOT="${INSTALL_ROOT:-$HOME/.local/share/vscode4googlebook}"
CONFIG_DIR="${CONFIG_DIR:-$HOME/.config/vscode4googlebook}"
CACHE_DIR="${CACHE_DIR:-$HOME/.cache/vscode4googlebook}"
BIN_DIR="${BIN_DIR:-$HOME/.local/bin}"
WORKSPACE_DIR="${WORKSPACE_DIR:-$HOME}"
ENABLE_SSH=1
DRY_RUN=0

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

usage() {
  cat <<'EOF'
Usage: setup-openvscode.sh [options]

Options:
  --backend <type>       Server backend: 'openvscode' (default) or 'code-serve-web'
  --token <token>        Auth token for the VS Code server (auto-generated if omitted)
  --port <port>          HTTP port for the VS Code server (default: 3000)
  --ssh-port <port>      Localhost SSH control channel port (default: 2222)
  --ssh-pubkey <key>     Ed25519/RSA public key to authorize for the Android app
  --version <tag>        OpenVSCode Server release tag or 'latest' (default: latest)
  --workspace <dir>      Default workspace folder (default: $HOME)
  --no-ssh               Skip setting up the local SSH control daemon
  --dry-run              Check environment and print actions without changing state
  -h, --help             Show this help message
EOF
}

log() { printf '[vscode4gb] %s\n' "$*"; }
warn() { printf '[vscode4gb][WARN] %s\n' "$*" >&2; }
die() { printf '[vscode4gb][ERROR] %s\n' "$*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --backend)     SERVER_BACKEND="${2:?Missing value for --backend}"; shift 2 ;;
    --token)       VSCODE_TOKEN="${2:?Missing value for --token}"; shift 2 ;;
    --port)        VSCODE_PORT="${2:?Missing value for --port}"; shift 2 ;;
    --ssh-port)    SSH_PORT="${2:?Missing value for --ssh-port}"; shift 2 ;;
    --ssh-pubkey)  SSH_PUBKEY="${2:?Missing value for --ssh-pubkey}"; shift 2 ;;
    --version)     OPENVSCODE_VERSION="${2:?Missing value for --version}"; shift 2 ;;
    --workspace)   WORKSPACE_DIR="${2:?Missing value for --workspace}"; shift 2 ;;
    --no-ssh)      ENABLE_SSH=0; shift ;;
    --dry-run)     DRY_RUN=1; shift ;;
    -h|--help)     usage; exit 0 ;;
    *)             die "Unknown argument: $1 (use --help)" ;;
  esac
done

case "$SERVER_BACKEND" in
  openvscode|code-serve-web) ;;
  *) die "Unsupported --backend '$SERVER_BACKEND'. Use 'openvscode' or 'code-serve-web'." ;;
esac

detect_arch() {
  local machine
  machine="$(uname -m)"
  case "$machine" in
    aarch64|arm64) echo "linux-arm64" ;;
    x86_64|amd64)  echo "linux-x64" ;;
    armv7l|armhf)  echo "linux-armhf" ;;
    *) die "Unsupported CPU architecture: $machine" ;;
  esac
}

generate_token() {
  if command -v openssl >/dev/null 2>&1; then
    openssl rand -hex 24
  elif [[ -r /dev/urandom ]]; then
    od -An -N24 -tx1 /dev/urandom | tr -d ' \n'
  else
    date +%s%N | sha256sum | cut -c1-48
  fi
}

resolve_version() {
  if [[ "$OPENVSCODE_VERSION" != "latest" ]]; then
    echo "$OPENVSCODE_VERSION"
    return
  fi
  local tag
  tag="$(curl -fsSL https://api.github.com/repos/gitpod-io/openvscode-server/releases/latest \
    | sed -n 's/.*"tag_name"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)"
  [[ -n "$tag" ]] || die "Failed to resolve latest OpenVSCode Server release from GitHub."
  echo "$tag"
}

find_sshd() {
  if command -v sshd >/dev/null 2>&1; then
    command -v sshd
  elif [[ -x /usr/sbin/sshd ]]; then
    echo "/usr/sbin/sshd"
  else
    echo ""
  fi
}

has_systemd_user() {
  command -v systemctl >/dev/null 2>&1 && systemctl --user show-environment >/dev/null 2>&1
}

ARCH="$(detect_arch)"
SSHD_BIN="$(find_sshd)"
SYSTEMD_USER=0
if has_systemd_user; then
  SYSTEMD_USER=1
fi

# Preserve existing token if re-running idempotently without --token
if [[ -z "$VSCODE_TOKEN" && -f "$CONFIG_DIR/config.env" ]]; then
  # shellcheck disable=SC1090
  source "$CONFIG_DIR/config.env" || true
fi
if [[ -z "$VSCODE_TOKEN" ]]; then
  VSCODE_TOKEN="$(generate_token)"
fi

log "Server backend        : $SERVER_BACKEND"
log "Detected architecture : $ARCH"
log "Server port           : 127.0.0.1:$VSCODE_PORT"
log "Local SSH channel     : $([[ "$ENABLE_SSH" -eq 1 ]] && echo "127.0.0.1:$SSH_PORT (sshd: ${SSHD_BIN:-not installed yet})" || echo "disabled")"
log "Install root          : $INSTALL_ROOT"
log "systemd --user        : $([[ "$SYSTEMD_USER" -eq 1 ]] && echo "available" || echo "unavailable (will use PID-managed daemon)")"

if [[ "$DRY_RUN" -eq 1 ]]; then
  log "Dry run complete — no changes made."
  exit 0
fi

command -v curl >/dev/null 2>&1 || die "curl is required."
command -v tar >/dev/null 2>&1 || die "tar is required."

mkdir -p "$INSTALL_ROOT" "$CONFIG_DIR" "$CACHE_DIR" "$BIN_DIR"
chmod 700 "$CONFIG_DIR"

# 1. Install or reuse selected VS Code server backend
CURRENT_LINK="$INSTALL_ROOT/current"
if [[ "$SERVER_BACKEND" == "code-serve-web" ]]; then
  CLI_OS="cli-${ARCH}"
  CODE_CLI_DIR="$INSTALL_ROOT/code-cli-${ARCH}"
  mkdir -p "$CODE_CLI_DIR"
  if [[ -x "$CODE_CLI_DIR/code" ]]; then
    log "Official VS Code CLI ($ARCH) is already installed."
  else
    DOWNLOAD_URL="https://code.visualstudio.com/sha/download?build=stable&os=${CLI_OS}"
    TMP_ARCHIVE="$CACHE_DIR/vscode-cli-${ARCH}.tar.gz"
    log "Downloading official VS Code CLI ($CLI_OS)..."
    curl -fL --progress-bar "$DOWNLOAD_URL" -o "$TMP_ARCHIVE"
    tar -xzf "$TMP_ARCHIVE" -C "$CODE_CLI_DIR"
    rm -f "$TMP_ARCHIVE"
    chmod +x "$CODE_CLI_DIR/code"
  fi
  RESOLVED_TAG="code-cli-stable"
  ln -sfn "$CODE_CLI_DIR" "$CURRENT_LINK"
  log "Linked current VS Code CLI -> $CURRENT_LINK"
else
  RESOLVED_TAG="$(resolve_version)"
  # Release tag format: openvscode-server-v1.96.4 -> tarball openvscode-server-v1.96.4-linux-arm64.tar.gz
  ARCHIVE_BASE="${RESOLVED_TAG}-${ARCH}"
  SERVER_DIR="$INSTALL_ROOT/$ARCHIVE_BASE"

  if [[ -x "$SERVER_DIR/bin/openvscode-server" ]]; then
    log "OpenVSCode Server $RESOLVED_TAG ($ARCH) is already installed."
  else
    DOWNLOAD_URL="https://github.com/gitpod-io/openvscode-server/releases/download/${RESOLVED_TAG}/${ARCHIVE_BASE}.tar.gz"
    TMP_ARCHIVE="$CACHE_DIR/${ARCHIVE_BASE}.tar.gz"
    log "Downloading $DOWNLOAD_URL ..."
    curl -fL --progress-bar "$DOWNLOAD_URL" -o "$TMP_ARCHIVE"
    log "Extracting to $INSTALL_ROOT ..."
    tar -xzf "$TMP_ARCHIVE" -C "$INSTALL_ROOT"
    rm -f "$TMP_ARCHIVE"
  fi

  ln -sfn "$SERVER_DIR" "$CURRENT_LINK"
  log "Linked current server -> $CURRENT_LINK"
fi

# 2. Configure user-scoped local SSH control channel (optional, enabled by default)
if [[ "$ENABLE_SSH" -eq 1 ]]; then
  if [[ -z "$SSHD_BIN" ]]; then
    if command -v apt-get >/dev/null 2>&1 && command -v sudo >/dev/null 2>&1; then
      log "Installing openssh-server for local SSH control channel..."
      sudo apt-get update -qq && sudo apt-get install -y -qq openssh-server
      SSHD_BIN="$(find_sshd)"
    else
      warn "sshd not found and cannot auto-install; skipping local SSH control channel."
      ENABLE_SSH=0
    fi
  fi
fi

if [[ "$ENABLE_SSH" -eq 1 ]]; then
  SSH_DIR="$CONFIG_DIR/ssh"
  mkdir -p "$SSH_DIR"
  chmod 700 "$SSH_DIR"

  HOST_KEY="$SSH_DIR/ssh_host_ed25519_key"
  if [[ ! -f "$HOST_KEY" ]]; then
    ssh-keygen -t ed25519 -f "$HOST_KEY" -N "" -q
    chmod 600 "$HOST_KEY"
  fi

  AUTH_KEYS="$SSH_DIR/authorized_keys"
  touch "$AUTH_KEYS"
  chmod 600 "$AUTH_KEYS"
  if [[ -n "$SSH_PUBKEY" ]] && ! grep -qxF "$SSH_PUBKEY" "$AUTH_KEYS"; then
    printf '%s\n' "$SSH_PUBKEY" >> "$AUTH_KEYS"
    log "Authorized Android app SSH public key."
  fi

  cat > "$SSH_DIR/sshd_config" <<EOF
# User-scoped local SSH control channel for VSCode4Googlebook
Port ${SSH_PORT}
ListenAddress 0.0.0.0
HostKey ${HOST_KEY}
PidFile ${CACHE_DIR}/sshd.pid
AuthorizedKeysFile ${AUTH_KEYS}
PasswordAuthentication no
KbdInteractiveAuthentication no
ChallengeResponseAuthentication no
PubkeyAuthentication yes
UsePAM no
AllowTcpForwarding yes
Subsystem sftp internal-sftp
EOF
  chmod 600 "$SSH_DIR/sshd_config"
fi

# 3. Write private config.env
cat > "$CONFIG_DIR/config.env" <<EOF
SERVER_BACKEND=${SERVER_BACKEND}
VSCODE_PORT=${VSCODE_PORT}
VSCODE_TOKEN=${VSCODE_TOKEN}
SSH_PORT=${SSH_PORT}
ENABLE_SSH=${ENABLE_SSH}
SSHD_BIN=${SSHD_BIN}
INSTALL_ROOT=${INSTALL_ROOT}
CURRENT_LINK=${CURRENT_LINK}
CONFIG_DIR=${CONFIG_DIR}
CACHE_DIR=${CACHE_DIR}
WORKSPACE_DIR=${WORKSPACE_DIR}
OPENVSCODE_VERSION=${RESOLVED_TAG}
EOF
chmod 600 "$CONFIG_DIR/config.env"

# 3b. Customize Welcome branding ("VSCode for Googlebook") and menu bar defaults
WORKBENCH_HTML="$CURRENT_LINK/out/vs/code/browser/workbench/workbench.html"
if [[ "$SERVER_BACKEND" == "openvscode" && -f "$WORKBENCH_HTML" ]] && command -v python3 >/dev/null 2>&1; then
  python3 -c "
import json, pathlib
prod = pathlib.Path('${CURRENT_LINK}/product.json')
if prod.exists():
    data = json.loads(prod.read_text())
    data['nameShort'] = 'VSCode for Googlebook'
    data['nameLong'] = 'VSCode for Googlebook'
    prod.write_text(json.dumps(data, indent=2) + '\n')
p = pathlib.Path('${WORKBENCH_HTML}')
html = p.read_text()
if 'vscode4googlebook-classic-menubar' not in html:
    snippet = '''\t\t<script id=\"vscode4googlebook-classic-menubar\">
\t\t\t(function () {
\t\t\t\ttry {
\t\t\t\t\tvar el = document.getElementById('vscode-workbench-web-configuration');
\t\t\t\t\tif (!el) return;
\t\t\t\t\tvar cfg = JSON.parse(el.getAttribute('data-settings') || '{}');
\t\t\t\t\tcfg.configurationDefaults = Object.assign({ 'window.menuBarVisibility': 'classic' }, cfg.configurationDefaults || {});
\t\t\t\t\tcfg.productConfiguration = Object.assign({}, cfg.productConfiguration || {}, {
\t\t\t\t\t\tnameShort: 'VSCode for Googlebook',
\t\t\t\t\t\tnameLong: 'VSCode for Googlebook'
\t\t\t\t\t});
\t\t\t\t\tel.setAttribute('data-settings', JSON.stringify(cfg));
\t\t\t\t} catch (e) {}
\t\t\t})();
\t\t</script>
'''
    idx = html.find('<meta id=\"vscode-workbench-web-configuration\"')
    if idx != -1:
        end = html.find('>', idx) + 1
        p.write_text(html[:end] + '\n' + snippet + html[end:])
" || true
fi

# 4. Install control script into ~/.local/bin
if [[ -f "$SCRIPT_DIR/vscode4gb-ctl.sh" ]]; then
  install -m 755 "$SCRIPT_DIR/vscode4gb-ctl.sh" "$BIN_DIR/vscode4gb-ctl"
  log "Installed control helper -> $BIN_DIR/vscode4gb-ctl"
fi

# 5. Install systemd --user unit files if systemd --user is active
if [[ "$SYSTEMD_USER" -eq 1 ]]; then
  UNIT_DIR="$HOME/.config/systemd/user"
  mkdir -p "$UNIT_DIR"

  if [[ "$SERVER_BACKEND" == "code-serve-web" ]]; then
    EXEC_START="${CURRENT_LINK}/code serve-web --host 0.0.0.0 --port \${VSCODE_PORT} --connection-token \${VSCODE_TOKEN} --accept-server-license-terms"
  else
    EXEC_START="${CURRENT_LINK}/bin/openvscode-server --host 0.0.0.0 --port \${VSCODE_PORT} --connection-token \${VSCODE_TOKEN} --default-folder \${WORKSPACE_DIR}"
  fi

  cat > "$UNIT_DIR/vscode4googlebook-server.service" <<EOF
[Unit]
Description=VSCode4Googlebook Server (${SERVER_BACKEND})
After=network.target

[Service]
Type=simple
EnvironmentFile=${CONFIG_DIR}/config.env
ExecStart=${EXEC_START}
Restart=on-failure
RestartSec=3

[Install]
WantedBy=default.target
EOF

  if [[ "$ENABLE_SSH" -eq 1 && -n "$SSHD_BIN" ]]; then
    cat > "$UNIT_DIR/vscode4googlebook-sshd.service" <<EOF
[Unit]
Description=VSCode4Googlebook Local SSH Control Channel
After=network.target

[Service]
Type=simple
ExecStart=${SSHD_BIN} -D -f ${CONFIG_DIR}/ssh/sshd_config
Restart=on-failure
RestartSec=3

[Install]
WantedBy=default.target
EOF
  fi

  systemctl --user daemon-reload
  systemctl --user enable vscode4googlebook-server.service >/dev/null 2>&1 || true
  if [[ "$ENABLE_SSH" -eq 1 ]]; then
    systemctl --user enable vscode4googlebook-sshd.service >/dev/null 2>&1 || true
  fi
  log "Configured systemd --user services."
fi

# 6. Start services via control helper if installed
if [[ -x "$BIN_DIR/vscode4gb-ctl" ]]; then
  "$BIN_DIR/vscode4gb-ctl" restart
fi

cat <<EOF

============================================================
VSCode4Googlebook VM Setup Complete!
  Server URL : http://127.0.0.1:${VSCODE_PORT}/?tkn=${VSCODE_TOKEN}
  SSH Control: $([[ "$ENABLE_SSH" -eq 1 ]] && echo "127.0.0.1:${SSH_PORT} (user: $(whoami))" || echo "disabled")
  Version    : ${RESOLVED_TAG} (${ARCH})
  Control CLI: ${BIN_DIR}/vscode4gb-ctl status
============================================================
EOF
