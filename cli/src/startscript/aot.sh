# P-250: the start-up cache of this toolchain (a JDK 25 AOT cache, docs/dialect.md "JVM settings and the start-up cache"): ${GOKT_HOME:-~/.gokt}/aot/gokt-<key>.aot, one file per
# Java command and class path. -Dgokt.aot.cache names it, the compiler creates it in the background when it is missing or the JVM refused it; GOKT_AOT=off turns it off.
gokt_aot=1
case "${GOKT_AOT:-}" in off|OFF|0|false|FALSE) gokt_aot= ;; esac
case " ${JAVA_OPTS:-} ${GOKT_JVM_OPTS:-} ${JAVA_TOOL_OPTIONS:-} ${JDK_JAVA_OPTIONS:-}" in
    *-Xshare*|*SharedArchiveFile*|*SharedClassListFile*|*DumpLoadedClassList*|*AOTCache*|*AOTMode*|*AOTConfiguration*) gokt_aot= ;;
esac
if [ -n "$gokt_aot" ] && [ -n "${GOKT_HOME:-${HOME:-}}" ] && command -v cksum >/dev/null 2>&1 ; then
    gokt_aot_file=${GOKT_HOME:-$HOME/.gokt}/aot/gokt-$( printf '%s\n%s' "$JAVACMD" "$CLASSPATH" | cksum | cut -d' ' -f1 ).aot
    case $gokt_aot_file in
        *[\"\'\\]*) ;;
        *)
            DEFAULT_JVM_OPTS="$DEFAULT_JVM_OPTS \"-Dgokt.aot.cache=$gokt_aot_file\""
            if [ -f "$gokt_aot_file" ] ; then
                DEFAULT_JVM_OPTS="$DEFAULT_JVM_OPTS \"-XX:AOTCache=$gokt_aot_file\" -Xlog:aot*=off,cds*=off -Dgokt.aot.used=true"
            fi ;;
    esac
fi
