FROM gradle:8.12-jdk21-corretto AS builder

WORKDIR /app

COPY build.gradle settings.gradle gradle.properties ./

RUN gradle --no-daemon dependencies

COPY . .

RUN gradle --no-daemon jar

FROM openapitools/openapi-generator-cli:v7.14.0

WORKDIR /local

COPY --from=builder /app/build/libs/codegen-plus-*.jar ./codegen-plus.jar

COPY ./etc/docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh

RUN chmod +x /usr/local/bin/docker-entrypoint.sh

ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
