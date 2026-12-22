FROM maven:3.9-amazoncorretto-25 AS builder

WORKDIR /app

COPY pom.xml .

RUN mvn dependency:go-offline

# The CLI jar comes first on the class path, so it must be the version the code is compiled with: both read
# openapi-generator.version from pom.xml.
RUN mvn --batch-mode --no-transfer-progress dependency:copy \
    -Dartifact="org.openapitools:openapi-generator-cli:$(mvn --quiet help:evaluate -Dexpression=openapi-generator.version -DforceStdout)" \
    -DoutputDirectory=/opt/cli -Dmdep.stripVersion=true

COPY . .

RUN mvn --batch-mode --no-transfer-progress clean install --activate-profiles docker

FROM eclipse-temurin:25-jre

ENV GEN_DIR=/opt/openapi-generator

WORKDIR /local

COPY --from=builder /opt/cli/openapi-generator-cli.jar ${GEN_DIR}/modules/openapi-generator-cli/target/openapi-generator-cli.jar

COPY --from=builder /app/target/codegen-plus.jar ./

COPY ./etc/generator.jvmopts ${GEN_DIR}/generator.jvmopts

COPY ./etc/docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh

RUN chmod +x /usr/local/bin/docker-entrypoint.sh

ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
