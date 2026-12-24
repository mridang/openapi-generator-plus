# Licences

The generator and the scripts of this package are licensed under the Apache License 2.0, see `LICENSE`.

`generator.js` and `generator.js.wasm` are the output of Oracle GraalVM Native Image and hold parts of GraalVM and of the Java class library. They are distributed unmodified and free of charge, under the [GraalVM Free Terms and Conditions](https://www.oracle.com/downloads/licenses/graal-free-license.html). `generator.js` carries the notices of the parts that are under the GNU General Public License version 2 with the Classpath Exception. Do not change the two files when you pass them on.

The module also holds the libraries the generator is built on, which keep their own licences. The main ones are [OpenAPI Generator](https://github.com/OpenAPITools/openapi-generator), [swagger-parser](https://github.com/swagger-api/swagger-parser), [swagger-core](https://github.com/swagger-api/swagger-core), [Jackson](https://github.com/FasterXML/jackson), [SnakeYAML](https://bitbucket.org/snakeyaml/snakeyaml), [Guava and Jimfs](https://github.com/google), and [Caffeine](https://github.com/ben-manes/caffeine) under the Apache License 2.0, [JMustache](https://github.com/samskivert/jmustache) under the BSD licence, and [SLF4J](https://www.slf4j.org) under the MIT licence.
