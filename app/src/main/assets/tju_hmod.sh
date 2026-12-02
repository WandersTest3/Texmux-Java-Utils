export PREFIX="${PREFIX:-/data/data/com.termux/files/usr}"
export HOME="${HOME:-/data/data/com.termux/files/home}"
export DEBIAN_FRONTEND=noninteractive
TJU_TOTAL=5

xp() {
  local p="$1"
  p="${p/#\~/$HOME}"
  p="${p/#\$HOME/$HOME}"
  p="${p/#\$PREFIX/$PREFIX}"
  printf '%s' "$p"
}

log() { printf '%s\n' "$*"; }

set -o pipefail
TJU_DIR="$HOME/.tju/jobs/$TJU_ID"
mkdir -p "$TJU_DIR"
echo $$ > "$TJU_DIR/pid"
: > "$TJU_DIR/artifacts"
TJU_TOKEN="$(cat "$TJU_DIR/token" 2>/dev/null)"
rm -f "$TJU_DIR/token"
START_TS="$(date +%s)"

status() { printf '%s\n' "$*" > "$TJU_DIR/status"; }
step() { log ""; log "##TJU_STEP## $1/$TJU_TOTAL $2"; status "RUNNING $1/$TJU_TOTAL $2"; }
warn() { log "##TJU_WARN## $1 ${2:-}"; }
cleanup() { command -v termux-wake-unlock >/dev/null 2>&1 && termux-wake-unlock >/dev/null 2>&1; return 0; }
fail() { log "##TJU_FAIL## $1 ${2:-}"; status "FAILED $1"; cleanup; exit 1; }
mask_token() { if [ -n "$TJU_TOKEN" ]; then sed "s#$TJU_TOKEN#***#g"; else cat; fi; }
trap 'status "CANCELLED"; log "##TJU_FAIL## CANCELLED"; cleanup; exit 143' TERM INT

command -v termux-wake-lock >/dev/null 2>&1 && termux-wake-lock >/dev/null 2>&1

need() {
  local cmd="$1" pkgname="$2"
  command -v "$cmd" >/dev/null 2>&1 && return 0
  log "Instalando $pkgname no Termux…"
  pkg install -y "$pkgname" < /dev/null 2>&1 | tail -n 3
  command -v "$cmd" >/dev/null 2>&1 && return 0
  log "Atualizando a lista de pacotes e tentando de novo…"
  pkg update -y < /dev/null 2>&1 | tail -n 2
  pkg install -y "$pkgname" < /dev/null 2>&1 | tail -n 3
  command -v "$cmd" >/dev/null 2>&1 || fail TOOL_INSTALL_FAILED "$pkgname"
}

step 1 "Verificando ferramentas"
WORK_BASE="$(xp "$WORK_BASE")"
DOWNLOAD_DIR="$(xp "$DOWNLOAD_DIR")"
OUT_DIR="$(xp "$OUT_DIR")"
ls "$DOWNLOAD_DIR" >/dev/null 2>&1 || fail STORAGE_PERMISSION
mkdir -p "$OUT_DIR" 2>/dev/null
[ -d "$OUT_DIR" ] && [ -w "$OUT_DIR" ] || fail COPY_FAILED "$OUT_DIR"
mkdir -p "$WORK_BASE" || fail WORKDIR_FAILED "$WORK_BASE"
avail="$(df -Pk "$HOME" 2>/dev/null | awk 'NR==2{print int($4/1024)}')"
[ -n "$avail" ] && [ "$avail" -lt 600 ] && fail DISK_LOW
if [ "$SRC_MODE" = zip ]; then need unzip unzip; else need git git; need curl curl; fi
need rustc rust
need cargo rust
if ! rustc --print target-list 2>/dev/null | grep -qx wasm32-unknown-unknown || [ ! -d "$PREFIX/lib/rustlib/wasm32-unknown-unknown" ]; then
  log "Instalando o alvo WebAssembly do Rust…"
  pkg install -y rust-std-wasm32-unknown-unknown < /dev/null 2>&1 | tail -n 3
  [ -d "$PREFIX/lib/rustlib/wasm32-unknown-unknown" ] || fail WASM_TARGET_MISSING
fi
log "Rust: $(rustc --version 2>/dev/null)"

TOOL_BIN="$PREFIX/bin/cargo-horizon-mod"
TOOL_STAMP="$HOME/.tju/hmod-tool.version"
if [ "$TOOL_REFRESH" = 1 ]; then rm -f "$TOOL_BIN" "$TOOL_STAMP"; fi
if [ ! -x "$TOOL_BIN" ]; then
  ARCH="$(uname -m)"
  case "$ARCH" in aarch64|arm64) ARCH=aarch64 ;; *) ARCH="" ;; esac
  GOT=0
  if [ -n "$ARCH" ]; then
    command -v curl >/dev/null 2>&1 || need curl curl
    BASE="https://github.com/WandersTest3/Texmux-Java-Utils/releases/download/hmod-tool"
    log "Baixando cargo-horizon-mod (ferramenta de mods do Pojarush)…"
    curl -fsSL --retry 2 -o "$TJU_DIR/tool" "$BASE/cargo-horizon-mod-$ARCH" 2>&1 | tail -n 2
    if [ -s "$TJU_DIR/tool" ]; then
      curl -fsL --retry 2 -o "$TJU_DIR/tool.sha256" "$BASE/cargo-horizon-mod-$ARCH.sha256" 2>/dev/null
      if [ -s "$TJU_DIR/tool.sha256" ]; then
        want="$(awk '{print $1}' "$TJU_DIR/tool.sha256")"
        have="$(sha256sum "$TJU_DIR/tool" | awk '{print $1}')"
        if [ "$want" != "$have" ]; then rm -f "$TJU_DIR/tool"; warn HMOD_TOOL_HASH; fi
      fi
      if [ -s "$TJU_DIR/tool" ]; then
        chmod 755 "$TJU_DIR/tool"
        probe="$("$TJU_DIR/tool" horizon-mod 2>&1)"
        case "$probe" in
          *"usage: cargo horizon-mod"*)
            mv -f "$TJU_DIR/tool" "$TOOL_BIN" && GOT=1
            log "cargo-horizon-mod instalado em $TOOL_BIN"
            ;;
          *)
            rm -f "$TJU_DIR/tool"
            warn HMOD_TOOL_BROKEN
            ;;
        esac
      fi
    fi
  fi
  if [ "$GOT" -eq 0 ]; then
    warn HMOD_TOOL_SOURCE
    need git git
    need clang clang
    TS="$HOME/.tju/hmod-tool-src"
    rm -rf "$TS"
    log "Baixando o código da ferramenta (Pojarush_Test3)…"
    GIT_TERMINAL_PROMPT=0 git clone -q --depth 1 https://github.com/WandersTest3/Pojarush_Test3 "$TS" 2>&1 | tail -n 3
    [ -d "$TS/horizon/crates/cargo-horizon-mod" ] || fail HMOD_TOOL_FAILED clone
    log "Compilando cargo-horizon-mod no celular (pode levar bastante tempo, feita só uma vez)…"
    ( cd "$TS/horizon" && cargo build --release -p cargo-horizon-mod -j 2 2>&1 | tail -n 25 )
    [ -x "$TS/horizon/target/release/cargo-horizon-mod" ] || fail HMOD_TOOL_FAILED build
    cp -f "$TS/horizon/target/release/cargo-horizon-mod" "$TOOL_BIN" || fail HMOD_TOOL_FAILED copy
    chmod 755 "$TOOL_BIN"
    rm -rf "$TS/horizon/target"
  fi
fi
HM="$TOOL_BIN"

step 2 "Obtendo o código do mod"
if [ "$SRC_MODE" = zip ]; then
  ZP="$ZIP_NAME"
  case "$ZP" in
    /*) ;;
    "~"*|"\$"*) ZP="$(xp "$ZP")" ;;
    *) ZP="$DOWNLOAD_DIR/$ZP" ;;
  esac
  if [ ! -f "$ZP" ] && [ -f "$ZP.zip" ]; then ZP="$ZP.zip"; fi
  if [ ! -f "$ZP" ]; then
    log "ZIPs encontrados em $DOWNLOAD_DIR:"
    ls -1t "$DOWNLOAD_DIR"/*.zip 2>/dev/null | head -8 | sed 's#.*/#  - #'
    fail ZIP_NOT_FOUND "$ZIP_NAME"
  fi
  NAME="$(basename "$ZP" .zip)"
  DEST="$WORK_BASE/$NAME"
  rm -rf "$DEST"
  mkdir -p "$DEST"
  log "Extraindo $ZP"
  unzip -q -o "$ZP" -d "$DEST" || fail ZIP_CORRUPT "$ZP"
else
  NAME="$(basename "$GIT_URL" .git)"
  DEST="$WORK_BASE/$NAME"
  rm -rf "$DEST"
  CL_URL="$GIT_URL"
  [ -n "$TJU_TOKEN" ] && CL_URL="${GIT_URL/https:\/\//https://x-access-token:$TJU_TOKEN@}"
  log "Clonando $GIT_URL${GIT_BRANCH:+ (branch $GIT_BRANCH)}"
  GOT=0
  if [ -n "$GIT_BRANCH" ]; then
    GIT_TERMINAL_PROMPT=0 git clone -q --depth 1 -b "$GIT_BRANCH" "$CL_URL" "$DEST" 2>&1 | mask_token
  else
    GIT_TERMINAL_PROMPT=0 git clone -q --depth 1 "$CL_URL" "$DEST" 2>&1 | mask_token
  fi
  [ "${PIPESTATUS[0]}" -eq 0 ] && GOT=1
  [ "$GOT" -eq 1 ] || fail CLONE_FAILED "$GIT_URL"
  git -C "$DEST" remote set-url origin "$GIT_URL" >/dev/null 2>&1
fi
echo "$DEST" > "$TJU_DIR/workdir"

step 3 "Localizando o mod"
find_mods() {
  find "$DEST" -maxdepth 4 -name horizon-mod.toml -not -path '*/target/*' -not -path '*/.git/*' 2>/dev/null | sort
}
MODS="$(find_mods)"
[ -n "$MODS" ] || fail HMOD_NO_MANIFEST "$NAME"
if [ -n "$MODULE" ]; then
  MROOT="$DEST/${MODULE#/}"
  MROOT="${MROOT%/}"
  [ -f "$MROOT/horizon-mod.toml" ] || { log "Mods encontrados:"; echo "$MODS" | sed "s#^$DEST/#  - #; s#/horizon-mod.toml##"; fail HMOD_MODULE_NOT_FOUND "$MODULE"; }
  ROOTS="$MROOT"
else
  ROOTS="$(echo "$MODS" | xargs -n1 dirname)"
fi
COUNT="$(echo "$ROOTS" | wc -l)"
log "Mods encontrados: $COUNT"
echo "$ROOTS" | sed "s#^$DEST/#  - #; s#^$DEST\$#  - (raiz)#"
if [ "$COUNT" -gt 1 ] && [ -z "$MODULE" ] && [ "$BUILD_ALL" != 1 ]; then
  fail HMOD_MODULE_REQUIRED "$COUNT"
fi

step 4 "Compilando o mod"
BUILT=0
FAILED_MODS=""
unset CARGO_TARGET_DIR
export CARGO_BUILD_JOBS=2
for R in $ROOTS; do
  MID="$(sed -n 's/^id *= *"\([^"]*\)".*/\1/p' "$R/horizon-mod.toml" | head -1)"
  MVER="$(sed -n 's/^version *= *"\([^"]*\)".*/\1/p' "$R/horizon-mod.toml" | head -1)"
  log ""
  log "== $MID $MVER ($R)"
  BARGS=""
  [ "$HM_DEBUG" = 1 ] && BARGS="--debug"
  ( cd "$R" && "$HM" horizon-mod build $BARGS 2>&1 | tail -n 60 )
  OUTF="$R/target/horizon-mod/$MID.hmod"
  if [ ! -s "$OUTF" ]; then
    FAILED_MODS="$FAILED_MODS $MID"
    warn HMOD_BUILD_FAILED "$MID"
    continue
  fi
  if [ "$HM_CHECK" = 1 ]; then
    log "check $MID.hmod"
    if ! ( cd "$R" && "$HM" horizon-mod check "$OUTF" 2>&1 | tail -n 30 ); then warn HMOD_CHECK_FAILED "$MID"; fi
  fi
  if [ "$HM_TEST" = 1 ] && ls "$R"/tests/*.toml >/dev/null 2>&1; then
    log "test $MID"
    if ! ( cd "$R" && "$HM" horizon-mod test $BARGS 2>&1 | tail -n 30 ); then warn HMOD_TEST_FAILED "$MID"; fi
  fi
  BUILT=$((BUILT+1))
  echo "$OUTF" > "$TJU_DIR/built.$BUILT"
done
[ "$BUILT" -gt 0 ] || fail HMOD_BUILD_FAILED "${FAILED_MODS# }"

step 5 "Copiando resultado"
i=1
while [ "$i" -le "$BUILT" ]; do
  F="$(cat "$TJU_DIR/built.$i")"
  cp -f "$F" "$OUT_DIR/" || fail COPY_FAILED "$OUT_DIR"
  log "Salvo: $OUT_DIR/$(basename "$F") ($(du -k "$F" | awk '{print $1}') KB)"
  echo "$OUT_DIR/$(basename "$F")" >> "$TJU_DIR/artifacts"
  i=$((i+1))
done
[ -z "$FAILED_MODS" ] || warn HMOD_BUILD_FAILED "${FAILED_MODS# }"

END_TS="$(date +%s)"
status "SUCCESS"
log "##TJU_DONE## $BUILT mod(s) em $((END_TS-START_TS))s"
cleanup
exit 0
