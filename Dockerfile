FROM gradle:9.1.0-jdk25-corretto AS builder

WORKDIR /app

COPY build.gradle settings.gradle gradle.properties ./

RUN gradle --no-daemon dependencies

# The CLI jar holds the upstream classes the generator runs against, so it must be the version the code is
# compiled with: both read openapiGeneratorVersion from build.gradle.
RUN gradle --no-daemon copyOpenapiGeneratorCli

COPY . .

RUN gradle --no-daemon jar

FROM eclipse-temurin:25-jre

ENV GEN_DIR=/opt/openapi-generator

WORKDIR /local

COPY --from=builder /app/build/cli/openapi-generator-cli.jar ${GEN_DIR}/modules/openapi-generator-cli/target/openapi-generator-cli.jar

COPY --from=builder /app/build/libs/codegen-plus-*.jar ./codegen-plus.jar

COPY ./etc/docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh

RUN chmod +x /usr/local/bin/docker-entrypoint.sh

ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
