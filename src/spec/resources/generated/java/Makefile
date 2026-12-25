.PHONY: install build test lint format analyze docs examples examples-run clean upgrade checkstyle

install:
	mvn dependency:go-offline -q -B

build:
	mvn compile -q -B

test:
	mvn test -q -B

lint:
	mvn spotless:check checkstyle:check spotbugs:check -q -B

checkstyle:
	mvn checkstyle:check -q -B

format:
	mvn spotless:apply -q -B

analyze:
	mvn compile spotbugs:check -q -B

upgrade:
	mvn rewrite:run -q -B

docs:
	mvn javadoc:javadoc -q -B -DfailOnWarnings=true -Ddoclint=all -DreportOutputDirectory=.out -DdestDir=docs

# src/examples/java is a test source root, so test-compile builds every file under examples.
examples:
	mvn test-compile -q -B

examples-run: examples
	SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL="$(API_BASE_URL)" SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN=placeholder mvn exec:java -q -B

clean:
	mvn clean -q -B
