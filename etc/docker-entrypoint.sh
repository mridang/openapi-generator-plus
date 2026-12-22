#!/usr/bin/env bash

set -euo pipefail

# GEN_DIR allows to share the entrypoint between Dockerfile and run-in-docker.sh (backward compatible)
GEN_DIR=${GEN_DIR:-/opt/openapi-generator}
JAVA_OPTS=${JAVA_OPTS:-"-DloggerPath=conf/log4j.properties"}

# The upstream name caches (camelize, underscore, escape: 200 entries for 5 s; sanitizeName: 500 entries
# for 10 s) are far smaller than the names of a large document (7,000 schemas), so every lookup misses
# and the name is computed again. They are sized by system properties that are read when the upstream
# class loads, before any code of this generator runs, so they can only be set on the command line.
# The cached values are pure functions of the name, so the size changes the time and never the output.
case "${JAVA_OPTS}" in
    *namecache.cachesize*) ;;
    *) JAVA_OPTS="${JAVA_OPTS} -Dorg.openapitools.codegen.utils.namecache.cachesize=${CODEGEN_NAME_CACHE_SIZE:-65536}" ;;
esac
case "${JAVA_OPTS}" in
    *namecache.expireafter.seconds*) ;;
    *) JAVA_OPTS="${JAVA_OPTS} -Dorg.openapitools.codegen.utils.namecache.expireafter.seconds=${CODEGEN_NAME_CACHE_SECONDS:-3600}" ;;
esac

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

# if CLI jar exists, check $1 against completions available in the CLI
if [[ -f "${codegen}" && -n "$(java ${JAVA_OPTS} -cp "${codegen}:/local/codegen-plus.jar" org.openapitools.codegen.OpenAPIGenerator completion | grep "^$1\$" )" ]]; then
    command=$1
    shift
    exec java ${JAVA_OPTS} -cp "${codegen}:/local/codegen-plus.jar" org.openapitools.codegen.OpenAPIGenerator "${command}" "$@"
elif [[ -n "$(echo $commands | tr ',' '\n' | grep "^$1\$" )" ]]; then
    # If CLI jar does not exist, and $1 is a known CLI command, build the CLI jar and run that command.
    if [[ ! -f "${codegen}" ]]; then
        (cd "${GEN_DIR}" && exec mvn -am -pl "modules/openapi-generator-cli" -Duser.home=$(dirname $MAVEN_CONFIG) package)
    fi
    command=$1
    shift
    exec java ${JAVA_OPTS} -cp "${codegen}:/local/codegen-plus.jar" org.openapitools.codegen.OpenAPIGenerator "${command}" "$@"
else
    # Pass args as linux commands. This allows us to do something like: docker run -it (-e…, -v…) image ls -la
    exec "$@"
fi
