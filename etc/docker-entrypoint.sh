#!/usr/bin/env bash

set -euo pipefail

# GEN_DIR allows to share the entrypoint between Dockerfile and run-in-docker.sh (backward compatible)
GEN_DIR=${GEN_DIR:-/opt/openapi-generator}
JAVA_OPTS=${JAVA_OPTS:-"-DloggerPath=conf/log4j.properties"}

# The options every run starts with. An option given later on the command line wins, so the name cache
# variables override this file and JAVA_OPTS overrides both.
jvm_opts=("@${GEN_DIR}/generator.jvmopts")
if [[ -n "${CODEGEN_NAME_CACHE_SIZE:-}" ]]; then
    jvm_opts+=("-Dorg.openapitools.codegen.utils.namecache.cachesize=${CODEGEN_NAME_CACHE_SIZE}")
fi
if [[ -n "${CODEGEN_NAME_CACHE_SECONDS:-}" ]]; then
    jvm_opts+=("-Dorg.openapitools.codegen.utils.namecache.expireafter.seconds=${CODEGEN_NAME_CACHE_SECONDS}")
fi

# The AOT cache the Dockerfile records. A JVM that cannot use it (another JVM build or class path) warns and
# starts without it, and it never changes the output. JAVA_OPTS=-XX:AOTMode=off turns it off.
if [[ -f "${GEN_DIR}/generator.aot" ]]; then
    jvm_opts+=("-XX:AOTCache=${GEN_DIR}/generator.aot")
fi

cli="${GEN_DIR}/modules/openapi-generator-cli"
codegen="${cli}/target/openapi-generator-cli.jar"

# We code in a list of commands here as source processing is potentially buggy (requires undocumented conventional use of annotations).
# A list of known commands helps us determine if we should compile CLI. There's an edge-case where a new command not added to this
# list won't be considered a "real" command. We can get around that a bit by checking CLI completions beforehand if it exists.
commands="config-help,generate,batch,help,list,meta,validate,version"

if [ $# == 0 ]; then
    echo "No command specified. Available commands:"
    for i in $(echo $commands | sed "s/,/ /g"); do
        echo "  $i"
    done
    exit
fi

# The project main class takes the stock commands and passes every one it does not own, unchanged, to the stock
# command line, so a known command is all this script has to recognise. One JVM start is saved on every run: the
# list of commands is the one above and no longer comes from asking the CLI for its completions.
main="io.github.mridang.codegen.Main"

if [[ -n "$(echo $commands | tr ',' '\n' | grep "^$1\$" )" ]]; then
    # If CLI jar does not exist, and $1 is a known CLI command, build the CLI jar and run that command.
    if [[ ! -f "${codegen}" ]]; then
        (cd "${GEN_DIR}" && exec mvn -am -pl "modules/openapi-generator-cli" -Duser.home=$(dirname $MAVEN_CONFIG) package)
    fi
    # Our jar comes first: a lookup of a generator constructs every generator registered in front of it, and the
    # stock jar registers more than 150. It is also the order the build and its tests run in.
    exec java "${jvm_opts[@]}" ${JAVA_OPTS} -cp "/local/codegen-plus.jar:${codegen}" "${main}" "$@"
else
    # Pass args as linux commands. This allows us to do something like: docker run -it (-e…, -v…) image ls -la
    exec "$@"
fi
