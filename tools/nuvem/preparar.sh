#!/usr/bin/env bash
# Prepara uma máquina Linux para rodar o que o CLAUDE.md pede antes do PR (#213, docs/operacao.md,
# "O Claude Code na nuvem"): o JDK e o Node nas versões do back/pom.xml, as dependências do front e do
# tools/ e o Chromium do Playwright fixado em tools/package.json.
#
#   bash tools/nuvem/preparar.sh          # instala o que falta e confere; sai com 1 se algo não bater
#   bash tools/nuvem/preparar.sh --hook   # o mesmo, para o hook SessionStart: sai sempre com 0 e o resumo
#                                         # (ou a falha) vai para a saída, que o Claude Code lê
#
# Nenhuma versão é escrita aqui: tudo vem do pom.xml e dos lockfiles, então subir o JDK ou o Node no pom
# basta. Idempotente: o que já está na versão certa não é baixado de novo. Instala em
# $COFRE_FERRAMENTAS (padrão ~/.cache/cofre-ferramentas), nunca no sistema, e exporta o JAVA_HOME e o
# PATH para a sessão ($CLAUDE_ENV_FILE) ou para os passos seguintes do GitHub Actions ($GITHUB_ENV).
# Com PREPARAR_DEPENDENCIAS_DO_SISTEMA=1, o Playwright instala também as bibliotecas do Chromium (apt).
set -Eeuo pipefail

modo_hook=false
[ "${1:-}" = "--hook" ] && modo_hook=true

raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
destino="${COFRE_FERRAMENTAS:-$HOME/.cache/cofre-ferramentas}"
log="$destino/preparar.log"

passo() { echo "==> $*"; }

# para o script: o JDK, o Node e o npm ci são a base de tudo o que vem depois
falhar() {
  trap - ERR
  echo "ERRO: $*"
  echo "Detalhes em $log; as últimas linhas:"
  tail -n 12 "$log" 2>/dev/null | sed 's/^/    /' || true
  if $modo_hook; then
    echo "O ambiente ficou incompleto: o que depende deste passo não roda nesta sessão. Diga isso ao usuário e no PR, em vez de supor que passou."
    exit 0
  fi
  exit 1
}
# qualquer outro erro (mv, sha256sum, disco cheio) também chega à saída, e no modo hook sai com 0
trap 'falhar "erro inesperado na linha $LINENO de tools/nuvem/preparar.sh"' ERR

# o que falta sem parar o script (o Chromium, a conferência): relatado no fim
problemas=()

mkdir -p "$destino"
: >"$log"

# roda um comando com a saída no log; se falhar, mostra o fim do log
executar() { "$@" >>"$log" 2>&1 || falhar "falhou: $*"; }

valor_do_pom() {
  sed -n "s:.*<$1>\(.*\)</$1>.*:\1:p" "$raiz/back/pom.xml" | head -n 1
}

versao_java="$(valor_do_pom java.version)"
versao_node="$(valor_do_pom nodeVersion)"    # com o "v", como no pom: v22.23.4
versao_npm="$(valor_do_pom npmVersion)"
[ -n "$versao_java" ] && [ -n "$versao_node" ] && [ -n "$versao_npm" ] ||
  falhar "não achei java.version, nodeVersion e npmVersion em back/pom.xml"

case "$(uname -m)" in
  x86_64) arq_jdk=x64; arq_node=x64 ;;
  aarch64 | arm64) arq_jdk=aarch64; arq_node=arm64 ;;
  *) falhar "arquitetura $(uname -m) não prevista" ;;
esac

maior_do_java() { "$1" -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -n 1; }

# ---------- JDK (Temurin, a versão maior do java.version) ----------

jdk="$destino/jdk-$versao_java"
if [ -x "$jdk/bin/java" ] && [ "$(maior_do_java "$jdk/bin/java")" = "$versao_java" ]; then
  passo "JDK $versao_java já instalado"
else
  passo "Baixando o JDK $versao_java (Temurin)"
  rm -rf "$jdk" "$jdk.tmp" && mkdir -p "$jdk.tmp"
  executar curl -fsSL --retry 3 -o "$destino/jdk.tar.gz" \
    "https://api.adoptium.net/v3/binary/latest/$versao_java/ga/linux/$arq_jdk/jdk/hotspot/normal/eclipse"
  executar tar -xzf "$destino/jdk.tar.gz" -C "$jdk.tmp" --strip-components=1
  rm -f "$destino/jdk.tar.gz"
  mv "$jdk.tmp" "$jdk"
fi

# ---------- Node e npm (nodeVersion e npmVersion do frontend-maven-plugin) ----------

node_dir="$destino/node-$versao_node"
if [ -x "$node_dir/bin/node" ] && [ "$("$node_dir/bin/node" -v)" = "$versao_node" ] &&
   [ "$(PATH="$node_dir/bin:$PATH" npm -v 2>/dev/null)" = "$versao_npm" ]; then
  passo "Node $versao_node e npm $versao_npm já instalados"
else
  passo "Baixando o Node $versao_node e o npm $versao_npm"
  rm -rf "$node_dir" "$node_dir.tmp" && mkdir -p "$node_dir.tmp"
  executar curl -fsSL --retry 3 -o "$destino/node.tar.xz" \
    "https://nodejs.org/dist/$versao_node/node-$versao_node-linux-$arq_node.tar.xz"
  executar tar -xJf "$destino/node.tar.xz" -C "$node_dir.tmp" --strip-components=1
  rm -f "$destino/node.tar.xz"
  executar env PATH="$node_dir.tmp/bin:$PATH" npm install -g --prefix "$node_dir.tmp" "npm@$versao_npm"
  mv "$node_dir.tmp" "$node_dir"
fi

export JAVA_HOME="$jdk"
export PATH="$jdk/bin:$node_dir/bin:$PATH"

# ---------- a sessão (ou os passos seguintes do CI) passa a usar o que foi instalado ----------

if [ -n "${CLAUDE_ENV_FILE:-}" ]; then
  { echo "export JAVA_HOME=\"$jdk\""; echo "export PATH=\"$jdk/bin:$node_dir/bin:\$PATH\""; } >>"$CLAUDE_ENV_FILE"
fi
if [ -n "${GITHUB_ENV:-}" ] && [ -n "${GITHUB_PATH:-}" ]; then
  echo "JAVA_HOME=$jdk" >>"$GITHUB_ENV"
  printf '%s\n' "$node_dir/bin" "$jdk/bin" >>"$GITHUB_PATH"
fi

# ---------- dependências do front e do tools/ (npm ci, só quando o lockfile mudou) ----------

for pasta in front tools; do
  marca="$raiz/$pasta/node_modules/.preparar-lock"
  esperado="$versao_node $(sha256sum "$raiz/$pasta/package-lock.json" | cut -d' ' -f1)"
  if [ -f "$marca" ] && [ "$(cat "$marca")" = "$esperado" ]; then
    passo "Dependências de $pasta/ já instaladas"
  else
    passo "npm ci em $pasta/"
    executar npm ci --prefix "$raiz/$pasta"
    echo "$esperado" >"$marca"
  fi
done

# ---------- Chromium do Playwright (a revisão que o Playwright de tools/ pede) ----------

passo "Chromium do Playwright"
args_playwright=(chromium)
[ "${PREPARAR_DEPENDENCIAS_DO_SISTEMA:-}" = 1 ] && args_playwright=(--with-deps chromium)
# o PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD da nuvem vale para o postinstall; aqui o download é o objetivo
if ! env -u PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD npx --prefix "$raiz/tools" playwright install "${args_playwright[@]}" >>"$log" 2>&1; then
  bloqueado="$(grep -o 'allows host "[^"]*"' "$log" | head -n 1 | cut -d'"' -f2 || true)"
  problemas+=("Chromium do Playwright não instalou${bloqueado:+: a rede do ambiente bloqueia $bloqueado (docs/operacao.md, \"O Claude Code na nuvem\")}; o comprovar-pr não roda")
fi

# ---------- conferência: o instalado bate com o pom e o comprovar-pr não aponta falta ----------

passo "Conferindo"
[ "$(maior_do_java java)" = "$versao_java" ] || problemas+=("o java do PATH não é o $versao_java")
[ "$(node -v)" = "$versao_node" ] || problemas+=("o node do PATH não é o $versao_node")
[ "$(npm -v)" = "$versao_npm" ] || problemas+=("o npm do PATH não é o $versao_npm")
command -v mvn >/dev/null || problemas+=("o Maven não está instalado (o script não instala o Maven)")
saida_checar="$(cd "$raiz" && node tools/comprovar-pr.mjs checar 2>&1)" || {
  echo "$saida_checar" >>"$log"
  while IFS= read -r linha; do problemas+=("comprovar-pr checar: ${linha#FALTA }"); done < <(echo "$saida_checar" | grep '^FALTA' || true)
}

maven="$(mvn -v 2>/dev/null | head -n 1 | sed 's/ (.*//' || true)"
echo "Java $versao_java ($JAVA_HOME), Node $versao_node, npm $versao_npm, ${maven:-sem Maven}."
if [ ${#problemas[@]} -eq 0 ]; then
  echo "Pronto: tudo o que o CLAUDE.md pede antes do PR roda nesta máquina, inclusive o comprovar-pr."
  exit 0
fi
echo "Falta:"
printf '  - %s\n' "${problemas[@]}"
echo "Detalhes em $log."
if $modo_hook; then
  echo "O que depende do que falta não roda nesta sessão. Diga isso ao usuário e no PR, em vez de supor que passou."
  exit 0
fi
exit 1
