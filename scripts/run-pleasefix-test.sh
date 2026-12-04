#!/usr/bin/env bash
# PDD 0.6.1-pleaseFix3 test launcher (IDS 1.0.16 §46, 1.0.17 §47, 1.0.18 §48).
#
#   scripts/run-pleasefix-test.sh verify                     Gradle clean test + build (JUnit summary, JAR check)
#   scripts/run-pleasefix-test.sh args    [opts]             print the JVM arguments (paste into a client launcher)
#   scripts/run-pleasefix-test.sh install <instanceDir>      put the JAR into <instanceDir>/mods (client instance)
#   scripts/run-pleasefix-test.sh server  <serverDir> [opts] install + start a NeoForge 21.1.228 dedicated server
#   scripts/run-pleasefix-test.sh summary <latest.log>       count the pleaseFix evidence lines in a log
#
# opts: --rollback=gls,regionIsolation,capArmedRetention,partialComponents,routeMerge,glsRearm,normalSeparation,capOmission   (turn single features off)
#       --legacy      LEGACY mode (all pleaseFix paths inactive; historical comparison)
#       --no-install  (server) do not touch the mods folder
#
# Older physical-destroy-deform-*.jar files are MOVED to mods/.pdd-disabled/ (never deleted).
# Use a backup world. Sable 2.0.6, Create 6.0.10 and Aeronautics 1.3.2 must already be installed.
set -euo pipefail

RELEASE=0.6.1-pleaseFix3
NEOFORGE=21.1.228
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAR="$ROOT/build/libs/physical-destroy-deform-$RELEASE.jar"
ARGS_FILE="$ROOT/scripts/pleasefix-jvm-args.txt"
FEATURES="gls regionIsolation capArmedRetention partialComponents routeMerge glsRearm normalSeparation capOmission"

die(){ echo "[pleasefix] ERROR: $*" >&2; exit 1; }

ROLLBACK="" LEGACY=0 INSTALL=1
parse_opts(){
  for a in "$@"; do
    case "$a" in
      --rollback=*) ROLLBACK="${a#--rollback=}";;
      --legacy) LEGACY=1;;
      --no-install) INSTALL=0;;
      *) die "unknown option: $a";;
    esac
  done
  for f in ${ROLLBACK//,/ }; do
    [[ " $FEATURES " == *" $f "* ]] || die "unknown pleaseFix feature '$f' (valid: $FEATURES)"
  done
}

# Effective argument list, one per line.
effective_args(){
  [[ -f "$ARGS_FILE" ]] || die "missing $ARGS_FILE"
  local line
  while IFS= read -r line || [[ -n "$line" ]]; do
    [[ -z "$line" ]] && continue
    if [[ $LEGACY -eq 1 && "$line" == -Dpdd.rootfix3.mode=* ]]; then line=-Dpdd.rootfix3.mode=LEGACY; fi
    for f in ${ROLLBACK//,/ }; do
      [[ "$line" == "-Dpdd.pleasefix.$f="* ]] && line="-Dpdd.pleasefix.$f=false"
    done
    printf '%s\n' "$line"
  done < "$ARGS_FILE"
}

ensure_jar(){
  if [[ ! -f "$JAR" ]]; then
    echo "[pleasefix] JAR not found, building: ./gradlew build --no-daemon"
    (cd "$ROOT" && ./gradlew build --no-daemon)
  fi
  [[ -f "$JAR" ]] || die "build did not produce $JAR"
}

install_jar(){
  local mods="$1/mods"
  mkdir -p "$mods"
  shopt -s nullglob
  local old
  for old in "$mods"/physical-destroy-deform-*.jar; do
    [[ "$(basename "$old")" == "$(basename "$JAR")" ]] && continue
    mkdir -p "$mods/.pdd-disabled"
    mv -f "$old" "$mods/.pdd-disabled/"
    echo "[pleasefix] moved old PDD JAR to mods/.pdd-disabled/: $(basename "$old")"
  done
  shopt -u nullglob
  cp -f "$JAR" "$mods/"
  echo "[pleasefix] installed $(basename "$JAR") -> $mods"
}

count(){ grep -cF -- "$1" "$2" 2>/dev/null || true; }

summary(){
  local log="$1"
  [[ -f "$log" ]] || die "log not found: $log"
  echo "================ PDD $RELEASE log summary: $log"
  echo "--- start lines"
  grep -F -- "[PDD-SESSION] phase=START" "$log" | tail -n 1 || echo "(no [PDD-SESSION] start line: PDD not loaded?)"
  grep -F -- "[PDD-PLEASEFIX] phase=START" "$log" | tail -n 1 || echo "(no [PDD-PLEASEFIX] start line: wrong JAR?)"
  echo "--- pleaseFix evidence (counts)"
  printf '  %-34s %s\n' "PLEASEFIX_GLS_PROVED"         "$(count PLEASEFIX_GLS_PROVED "$log")"
  printf '  %-34s %s\n' "PLEASEFIX_CAP_ARMED_RETAINED" "$(count PLEASEFIX_CAP_ARMED_RETAINED "$log")"
  printf '  %-34s %s\n' "PLEASEFIX_PARTIAL_COMPONENT"  "$(count PLEASEFIX_PARTIAL_COMPONENT "$log")"
  printf '  %-34s %s\n' "COMPONENT_DISCARDED"          "$(count COMPONENT_DISCARDED "$log")"
  printf '  %-34s %s\n' "PLEASEFIX_ROUTE_MERGED"       "$(count PLEASEFIX_ROUTE_MERGED "$log")"
  printf '  %-34s %s\n' "PLEASEFIX_GLS_REARM (proved)" "$(grep -F -- PLEASEFIX_GLS_REARM "$log" 2>/dev/null | grep -vcF PLEASEFIX_GLS_REARM_REJECTED || true)"
  printf '  %-34s %s\n' "PLEASEFIX_GLS_REARM_REJECTED" "$(count PLEASEFIX_GLS_REARM_REJECTED "$log")"
  printf '  %-34s %s\n' "CANDIDATE_GLS_REARM_PROVED"   "$(count CANDIDATE_GLS_REARM_PROVED "$log")"
  printf '  %-34s %s\n' "ROUTE_AMBIGUOUS (should drop)" "$(count ROUTE_AMBIGUOUS "$log")"
  printf '  %-34s %s\n' "PROVED_CAP_OMITTED_FIRST_RECORD" "$(count PROVED_CAP_OMITTED_FIRST_RECORD "$log")"
  printf '  %-34s %s\n' "PROVED_REARM_CAP_OMITTED"     "$(count PROVED_REARM_CAP_OMITTED "$log")"
  printf '  %-34s %s\n' "NORMAL_AXIS_SEPARATION_1_32"  "$(count NORMAL_AXIS_SEPARATION_1_32 "$log")"
  printf '  %-34s %s\n' "CONTACT_BEGAN_PREVIOUS_TICK"  "$(count CONTACT_BEGAN_PREVIOUS_TICK "$log")"
  printf '  %-34s %s\n' "[PDD-ROOTFIX3-ACTUAL]"        "$(count '[PDD-ROOTFIX3-ACTUAL]' "$log")"
  printf '  %-34s %s\n' "  ... actualCredit=true"      "$(grep -F -- '[PDD-ROOTFIX3-ACTUAL]' "$log" 2>/dev/null | grep -cF 'actualCredit=true' || true)"
  echo "--- GLS refusal reasons (|GLS_<reason>)"
  grep -oE '\|GLS_[A-Z_]+' "$log" 2>/dev/null | sort | uniq -c | sort -rn || true
  echo "--- errors mentioning PDD"
  grep -E 'ERROR|Exception' "$log" 2>/dev/null | grep -ciE 'pdd|physicaldestroydeform' || true
  echo "================"
}

cmd="${1:-}"; shift || true
case "$cmd" in
  verify)
    cd "$ROOT"
    ./gradlew clean test --no-daemon
    ./gradlew build --no-daemon
    ls -l "$JAR"
    ;;
  args)
    parse_opts "$@"
    effective_args | paste -sd' ' -
    ;;
  install)
    [[ $# -ge 1 ]] || die "usage: $0 install <instanceDir>"
    dir="$1"; shift; parse_opts "$@"
    ensure_jar; install_jar "$dir"
    echo "[pleasefix] add these JVM arguments in the launcher (instance settings -> Java/JVM arguments):"
    effective_args | paste -sd' ' -
    echo "[pleasefix] after the test: $0 summary \"$dir/logs/latest.log\""
    ;;
  server)
    [[ $# -ge 1 ]] || die "usage: $0 server <serverDir> [opts]"
    dir="$(cd "$1" && pwd)"; shift; parse_opts "$@"
    command -v java >/dev/null || die "java (21) not on PATH"
    java -version 2>&1 | grep -qE 'version "21' || echo "[pleasefix] WARNING: Java 21 expected: $(java -version 2>&1 | head -n 1)"
    unix_args="libraries/net/neoforged/neoforge/$NEOFORGE/unix_args.txt"
    [[ -f "$dir/$unix_args" ]] || die "$dir is not a NeoForge $NEOFORGE server (missing $unix_args; run the NeoForge installer with --installServer first)"
    if [[ $INSTALL -eq 1 ]]; then ensure_jar; install_jar "$dir"; fi
    effective_args > "$dir/pdd-pleasefix-jvm-args.txt"
    [[ -f "$dir/user_jvm_args.txt" ]] || printf -- '-Xmx6G\n' > "$dir/user_jvm_args.txt"
    echo "[pleasefix] JVM: $(paste -sd' ' "$dir/pdd-pleasefix-jvm-args.txt")"
    cd "$dir"
    set +e
    java @user_jvm_args.txt @pdd-pleasefix-jvm-args.txt "@$unix_args" nogui
    rc=$?
    set -e
    echo "[pleasefix] server exited with code $rc"
    [[ -f logs/latest.log ]] && summary logs/latest.log
    exit $rc
    ;;
  summary)
    [[ $# -ge 1 ]] || die "usage: $0 summary <latest.log>"
    summary "$1"
    ;;
  *)
    sed -n '2,16p' "$0"; exit 2;;
esac
