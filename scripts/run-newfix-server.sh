#!/usr/bin/env bash
# Run from an installed NeoForge server directory.
set -euo pipefail
version=${1:?Pass the installed NeoForge version, for example 21.1.267}
args="libraries/net/neoforged/neoforge/$version/unix_args.txt"
[[ -r "$args" ]] || { echo "Missing $args" >&2; exit 1; }
user_args=()
[[ ! -f user_jvm_args.txt ]] || user_args+=(@user_jvm_args.txt)
exec java "${user_args[@]}" -Dpdd.logs=ALL -Dpdd.rog.enabled=true \
  -Dpdd.diagnostics.mode=DEBUG -Dpdd.rog.maxPerTick=192 \
  -Dpdd.rog.maxCharsPerTick=131072 "@$args" nogui
