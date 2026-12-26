FROM gradle:9.9.4-jdk25-corretto AS builder

WORKDIR /app

COPY build.gradle settings.gradle gradle.properties ./

RUN gradle --no-daemon dependencies

# The CLI jar holds the upstream classes the generator runs against, so it must be the version the code is
# compiled with: both read openapiGeneratorVersion from build.gradle.
RUN gradle --no-daemon copyOpenapiGeneratorCli

COPY . .

RUN gradle --no-daemon jar

FROM eclipse-temurin:25-jre AS runtime

ENV GEN_DIR=/opt/openapi-generator

WORKDIR /local

COPY --from=builder /app/build/cli/openapi-generator-cli.jar ${GEN_DIR}/modules/openapi-generator-cli/target/openapi-generator-cli.jar

COPY --from=builder /app/build/libs/codegen-plus-*.jar ./codegen-plus.jar

COPY ./etc/generator.jvmopts ${GEN_DIR}/generator.jvmopts

COPY ./etc/docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh

RUN chmod +x /usr/local/bin/docker-entrypoint.sh

ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]

# The AOT cache holds the loaded and linked classes of a run and the profiles of its methods, so the JIT
# compiler starts with them. It is recorded in the image it is used in, because the JVM refuses a cache of
# another JVM build or class path. The run covers all twelve languages, since the image serves any of them.
FROM runtime AS trainer

COPY --from=builder /app/src/spec/resources/specs/petstore/openapi.yaml /tmp/openapi.yaml

RUN JAVA_OPTS="-XX:AOTCacheOutput=${GEN_DIR}/generator.aot" docker-entrypoint.sh generate \
    -i /tmp/openapi.yaml -o /tmp/sdk --skip-validate-spec --additional-properties skipFormatter=true \
    -g java-plus,kotlin-plus,csharp-plus,php-plus,python-plus,ruby-plus,node-plus,dart-plus,go-plus,rust-plus,swift-plus,elixir-plus \
    && JAVA_OPTS="-XX:AOTMode=on" docker-entrypoint.sh version

FROM runtime

COPY --from=trainer ${GEN_DIR}/generator.aot ${GEN_DIR}/generator.aot
