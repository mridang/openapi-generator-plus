#!/bin/bash
# One-shot setup for running this repo's build and specs inside a Claude Code cloud sandbox
# (Ubuntu VM, GitHub zip/API downloads blocked, all HTTPS through an agent proxy with its own CA).
# Run as root, once per fresh sandbox:  bash etc/cloud-sandbox-setup.sh
# After a sandbox restart (dockerd and the forwarders die), run only:  /usr/local/bin/ccr-up.sh
# Then in each shell:  export PATH=/usr/local/share/ccr/shim:$PATH
set -euo pipefail
STATE=/var/lib/ccr; SHIM=/usr/local/share/ccr/shim
mkdir -p "$STATE" "$SHIM"

echo "== 1/6 devbox (needs releases.jetify.com reachable)"
command -v devbox >/dev/null || curl -fsSL https://get.jetify.com/devbox | bash -s -- -f

echo "== 2/6 nix shim: resolve devbox's github:NixOS/nixpkgs over git (api.github.com is blocked)"
cat > "$SHIM/nix" <<'EOF'
#!/bin/bash
# Session shim: resolve devbox's github:NixOS/nixpkgs input over git (the GitHub API is blocked here).
REAL=/nix/var/nix/profiles/default/bin/nix
for a in "$@"; do
  case "$a" in
    *.devbox/gen/flake*)
      exec "$REAL" "$@" --override-input nixpkgs 'git+https://github.com/NixOS/nixpkgs?rev=01b6809f7f9d1183a2b3e081f0a1e6f8f415cb09&shallow=1'
      ;;
  esac
done
exec "$REAL" "$@"
EOF
chmod +x "$SHIM/nix"

echo "== 3/6 docker runtime wrapper (CA + proxy + apt https + example.com + exec env)"
cat > /usr/local/bin/runc-ccr <<'EOF'
#!/bin/bash
# Sandbox shim: make every container trust the agent-proxy CA and reach the proxy via the bridge forwarder.
REAL=/usr/bin/runc
GW=172.17.0.1
bundle=""; create=0; execp=""; a=("$@")
for ((i=0;i<${#a[@]};i++)); do
  case "${a[i]}" in
    create) create=1;;
    --process|-p) execp="${a[i+1]}";;
    --process=*) execp="${a[i]#--process=}";;
    --bundle|-b) bundle="${a[i+1]}";;
    --bundle=*) bundle="${a[i]#--bundle=}";;
  esac
done
if [ "$create" = 1 ] && [ -f "$bundle/config.json" ]; then
  jq --arg ca /etc/ssl/ccr-ca-bundle.crt --arg gw "$GW" --arg px "http://$GW:38044" '
    (
      (["SSL_CERT_FILE","CURL_CA_BUNDLE","REQUESTS_CA_BUNDLE","PIP_CERT","NODE_EXTRA_CA_CERTS","CARGO_HTTP_CAINFO","GIT_SSL_CAINFO","BUNDLE_SSL_CA_CERT","HEX_CACERTS_PATH","AWS_CA_BUNDLE","DENO_CERT","NIX_SSL_CERT_FILE"] | map(. + "=" + $ca))
      + ["HTTPS_PROXY=" + $px, "https_proxy=" + $px,
         "NO_PROXY=localhost,127.0.0.1,::1,chasm,squid,host.docker.internal,172.16.0.0/12,10.0.0.0/8,192.168.0.0/16",
         "no_proxy=localhost,127.0.0.1,::1,chasm,squid,host.docker.internal,172.16.0.0/12,10.0.0.0/8,192.168.0.0/16",
         "JAVA_TOOL_OPTIONS=-Dhttps.proxyHost=" + $gw + " -Dhttps.proxyPort=38044 -Dhttp.nonProxyHosts=localhost|127.*|chasm|squid|host.docker.internal|172.*|10.*|192.168.* -Djavax.net.ssl.trustStore=/etc/ssl/ccr-java-cacerts -Djavax.net.ssl.trustStoreType=JKS"]
    ) as $add
    | ($add | map(split("=")[0])) as $keys
    | .process.env = (((.process.env // []) | map(select(((split("=")[0]) as $k | ($keys | index($k))) == null))) + $add)
    | .mounts += [{"destination": $ca, "type": "bind", "source": "/root/.ccr/ca-bundle.crt", "options": ["rbind","ro"]}, {"destination": "/etc/ssl/ccr-java-cacerts", "type": "bind", "source": "/etc/ssl/certs/java/cacerts", "options": ["rbind","ro"]}]
  ' "$bundle/config.json" > "$bundle/config.json.ccr" && mv "$bundle/config.json.ccr" "$bundle/config.json"
  # Debian/Ubuntu: apt mirrors are plain http (the proxy only tunnels https) -> mount https copies, and the CA bundle at the system path.
  root=$(jq -r '.root.path // "rootfs"' "$bundle/config.json"); case "$root" in /*) ;; *) root="$bundle/$root";; esac
  mkdir -p /var/lib/ccr/apt
  extra='[]'
  for f in /etc/apt/sources.list /etc/apt/sources.list.d/debian.sources /etc/apt/sources.list.d/ubuntu.sources; do
    if [ -f "$root$f" ]; then
      tmp="/var/lib/ccr/apt/$(basename "$(dirname "$bundle")")-$(basename "$f")"
      sed 's#http://#https://#g' "$root$f" > "$tmp"
      extra=$(echo "$extra" | jq --arg d "$f" --arg s "$tmp" '. + [{"destination":$d,"type":"bind","source":$s,"options":["rbind","ro"]}]')
    fi
  done
  if [ -d "$root/etc/apt" ]; then
    printf 'Acquire::https::CaInfo "/etc/ssl/ccr-ca-bundle.crt";\n' > /var/lib/ccr/apt/99ccr
    extra=$(echo "$extra" | jq '. + [{"destination":"/etc/apt/apt.conf.d/99ccr","type":"bind","source":"/var/lib/ccr/apt/99ccr","options":["rbind","ro"]}]')
  fi
  hosts=$(jq -r '.mounts[] | select(.destination=="/etc/hosts") | .source' "$bundle/config.json" | head -1)
  if [ -n "$hosts" ] && [ -f "$hosts" ] && ! grep -q ' example.com$' "$hosts"; then echo "$GW example.com" >> "$hosts"; fi
  if [ "$extra" != "[]" ]; then
    jq --argjson m "$extra" '.mounts += $m' "$bundle/config.json" > "$bundle/config.json.ccr" && mv "$bundle/config.json.ccr" "$bundle/config.json"
  fi
fi
if [ -n "$execp" ] && [ -f "$execp" ]; then
  jq --arg ca /etc/ssl/ccr-ca-bundle.crt --arg gw "$GW" --arg px "http://$GW:38044" '
    (
      (["SSL_CERT_FILE","CURL_CA_BUNDLE","REQUESTS_CA_BUNDLE","PIP_CERT","NODE_EXTRA_CA_CERTS","CARGO_HTTP_CAINFO","GIT_SSL_CAINFO","BUNDLE_SSL_CA_CERT","HEX_CACERTS_PATH","AWS_CA_BUNDLE","DENO_CERT","NIX_SSL_CERT_FILE"] | map(. + "=" + $ca))
      + ["HTTPS_PROXY=" + $px, "https_proxy=" + $px,
         "NO_PROXY=localhost,127.0.0.1,::1,chasm,squid,host.docker.internal,172.16.0.0/12,10.0.0.0/8,192.168.0.0/16",
         "no_proxy=localhost,127.0.0.1,::1,chasm,squid,host.docker.internal,172.16.0.0/12,10.0.0.0/8,192.168.0.0/16",
         "JAVA_TOOL_OPTIONS=-Dhttps.proxyHost=" + $gw + " -Dhttps.proxyPort=38044 -Dhttp.nonProxyHosts=localhost|127.*|chasm|squid|host.docker.internal|172.*|10.*|192.168.* -Djavax.net.ssl.trustStore=/etc/ssl/ccr-java-cacerts -Djavax.net.ssl.trustStoreType=JKS"]
    ) as $add
    | ($add | map(split("=")[0])) as $keys
    | .env = (((.env // []) | map(select(((split("=")[0]) as $k | ($keys | index($k))) == null))) + $add)
  ' "$execp" > "$execp.ccr" && cat "$execp.ccr" > "$execp"; rm -f "$execp.ccr"
fi
exec "$REAL" "$@"
EOF
chmod +x /usr/local/bin/runc-ccr
mkdir -p /etc/docker
cat > /etc/docker/daemon.json <<'EOF'
{"default-runtime":"ccr","registry-mirrors":["https://mirror.gcr.io"],"runtimes":{"ccr":{"runtimeType":"io.containerd.runc.v2","options":{"BinaryName":"/usr/local/bin/runc-ccr"}}}}

EOF
# Java truststore (JKS) that also trusts the proxy CA; the wrapper mounts it into every container.
mkdir -p /etc/ssl/certs/java
if command -v keytool >/dev/null && [ -s /etc/ssl/certs/java/cacerts ]; then
  keytool -list -keystore /etc/ssl/certs/java/cacerts -storepass changeit -alias ccr-agent-proxy >/dev/null 2>&1 || \
    keytool -importcert -noprompt -alias ccr-agent-proxy -file /root/.ccr/agent-proxy-ca.crt -keystore /etc/ssl/certs/java/cacerts -storepass changeit
fi

echo "== 4/6 plumbing script: dockerd, proxy forwarders (port read from HTTPS_PROXY), 192.0.2.1 firewall rule"
cat > /usr/local/bin/ccr-up.sh <<'EOF'
#!/bin/bash
# Bring up the sandbox container plumbing: dockerd, proxy forwarders, firewall rule.
D=/var/lib/ccr
pgrep -x dockerd >/dev/null || { nohup dockerd > $D/dockerd.log 2>&1 & }
for i in $(seq 1 30); do docker info >/dev/null 2>&1 && break; sleep 1; done
# The agent proxy port changes per session; read it from HTTPS_PROXY (fall back to the CCR README value).
PP=$(echo "${HTTPS_PROXY:-}" | sed -E 's#.*:([0-9]+)/?$#\1#'); [ -n "$PP" ] || PP=$(grep -o 'http://127.0.0.1:[0-9]*' /root/.ccr/README.md | head -1 | sed 's/.*://')
pkill -f 'socat TCP-LISTEN:38044' 2>/dev/null; pkill -f 'socat TCP-LISTEN:443' 2>/dev/null; sleep 1
GW=$(docker network inspect bridge --format '{{(index .IPAM.Config 0).Gateway}}')
nohup socat TCP-LISTEN:38044,bind=$GW,fork,reuseaddr TCP:127.0.0.1:$PP > $D/socat.log 2>&1 &
nohup socat TCP-LISTEN:443,bind=$GW,reuseaddr,fork PROXY:127.0.0.1:example.com:443,proxyport=$PP > $D/socat443.log 2>&1 &
# 192.0.2.1 is this machine's real gateway; tests expect TEST-NET-1 to silently drop, so drop container traffic to it.
iptables -C FORWARD -s 172.16.0.0/12 -d 192.0.2.1 -j DROP 2>/dev/null || iptables -I FORWARD -s 172.16.0.0/12 -d 192.0.2.1 -j DROP
echo "gw=$GW docker=$(docker info >/dev/null 2>&1 && echo up || echo DOWN) 38044=$(ss -ltn | grep -c ':38044') 443=$(ss -ltn | grep -c "$GW:443")"
EOF
chmod +x /usr/local/bin/ccr-up.sh
/usr/local/bin/ccr-up.sh

echo "== 5/6 PHP: composer plugin that downloads package zips from proxy.golang.org instead of api.github.com (blocked)"
# Covers most packages; a few (new tags, phpstan/phpstan) still 404 -> see docs below. Plugin itself installs from git.
COMPOSER_IMG=$(grep -o 'composer:2@sha256:[0-9a-f]*' src/spec/java/io/github/mridang/codegen/spec/php/PhpSpec.java | head -1)
CH=/root/.cache/php/composer; mkdir -p "$CH"
[ -f "$CH/composer.json" ] || echo '{"config":{"allow-plugins":{"shyim/composer-go-proxy":true}}}' > "$CH/composer.json"
docker run --rm --label parity.guard=1 -v "$CH":/ch -e COMPOSER_HOME=/ch -e COMPOSER_ALLOW_SUPERUSER=1 "$COMPOSER_IMG" \
  composer global require shyim/composer-go-proxy -n --prefer-source --ignore-platform-reqs || echo "WARN: plugin install failed"

echo "== 6/6 done. Not automated (do by hand if wanted):"
echo "  * devbox.json: remove the swift package line (github:mridang/nixpkgs is unreachable); do not commit that edit."
echo "  * run: export PATH=$SHIM:\$PATH ; devbox run -- mvn verify -Dgroups=<lang>"
echo "  * Disk: ~70 GiB cap. Rust cache (~7G) and Docker images (~23G) dominate; run fewer languages at once."
