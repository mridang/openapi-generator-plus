# Naming inventory (migration checklist)

This page lists every place in the generator that computes a name: a type, file, import path, field, enum member, method, Options, Response or Error type, union constructor, parameter or casing of an identifier. It is the checklist for the single naming pass (`generators/naming/NameRegistry`). Each site is migrated to a registry lookup, and the legacy mechanism is deleted in the same change. The lists below are generated from the source at this commit; line numbers refer to it.

## Counts

| Group | Sites | Notes |
|---|---|---|
| Legacy naming methods (`toModelName`, `toVarName`, `toEnumName`, `toEnumVarName`, `toEnumValue`, `toOperationId`, `toModelFilename`, `toModelImport`, `toApiName`, `toApiFilename`, `toParamName`, `escapeReservedWord`, `sanitizeName`, `formatOperationId`, `operationTypeStem`, `fixEnumDefaultMember`, `dedupeEnumNames`, `digitPrefix`, `NamePipeline` calls, collision prefix and SDK-own type names) | 210 | Java call sites and definitions, section 1 |
| Casing calls (`NamingConvention.*` and `StringUtils.camelize/underscore`) | 190 | Section 2 |
| Mustache casing lambdas in templates (`camelcase`, `pascalcase`, `snakecase`, `uppercase`, `lowercase`, `elixirSnake`, `rubySnake`, `rubyConst`, `ctorParam`, `noSpaces`, `unraw`, `elixirEnumWire`, `kotlinDollar`) | 115 | Section 3 |
| Operation nickname (`op.nickname`) for return types | 2 | `AbstractBetterCodegen` lines 9014 and 9032 |
| Model file map keyed by class (`modelFileByClass`), the Python and per-language file maps | 3 | `AbstractBetterCodegen` 2913, 6045, 13883 |
| Total name-computing lines | 520 | 210 + 190 + 115 + 2 + 3 |

Template names that are not computed (a template printing `{{classname}}`, `{{operationId}}`, `{{nameInCamelCase}}`) are consumers. They are counted when the Java side fills them.

## 1. Java call sites and definitions

Each line is a call or a definition of a legacy naming method, or a `NamePipeline` or `ModelDescriptor.digitPrefix` use.

```
generators/NamingConvention.java:28:     * <p>Not simply {@code camelize(input, LOWERCASE_FIRST_LETTER)}: that
generators/NamingConvention.java:33:     * {@code underscore()} understands acronym runs, which is why the
generators/NamingConvention.java:45:            return lowercaseLeadingAcronym(StringUtils.camelize(input));
generators/NamingConvention.java:53:            return StringUtils.camelize(input);
generators/NamingConvention.java:61:            return StringUtils.underscore(input);
generators/NamingConvention.java:69:            return StringUtils.underscore(input).replace('_', '-');
generators/NamingConvention.java:77:            return StringUtils.underscore(input).toUpperCase(Locale.ROOT);
generators/python/PythonModelDescriptor.java:55:            .digitPrefix("n")
generators/go/GoModelDescriptor.java:97:                .digitPrefix("N")
generators/go/BetterGoCodegen.java:84:                        org.openapitools.codegen.utils.StringUtils.underscore(className) + ".go")
generators/go/BetterGoCodegen.java:676:    public String modelFileFolder() {
generators/go/BetterGoCodegen.java:797:                                    : toEnumVarName(value, enumBase);
generators/go/BetterGoCodegen.java:2169:    protected Set<String> sdkOwnTypeNames() {
generators/elixir/ElixirModelDescriptor.java:46:                .digitPrefix("n")
generators/DescriptorTypes.java:104:     * @param toModelName the language's model name function
generators/DescriptorTypes.java:108:            Set<String> primitives, UnaryOperator<String> toModelName) {
generators/DescriptorTypes.java:113:            return primitives.contains(mapped) ? mapped : toModelName.apply(mapped);
generators/DescriptorTypes.java:121:        return toModelName.apply(mapped);
generators/dart/DartModelDescriptor.java:55:            .digitPrefix("n")
generators/dart/DartModelDescriptor.java:73:            // index becomes index2 there too, not only through toEnumVarName.
generators/elixir/BetterElixirCodegen.java:343:                        org.openapitools.codegen.utils.StringUtils.underscore(className) + ".ex")
generators/elixir/BetterElixirCodegen.java:1377:     * would shadow the SDK's own binding, so the shared {@code toParamName}
generators/rust/RustModelDescriptor.java:66:                .digitPrefix("_")
generators/rust/BetterRustCodegen.java:1657:     * A response that names a model renamed by {@link #toModelName} (a schema called
generators/AbstractBetterCodegen.java:1471:                RawSpecReader.componentNames(getInputSpec()), this::toModelName)
generators/AbstractBetterCodegen.java:2511:     * normalised via {@link #toVarName(String)}.
generators/AbstractBetterCodegen.java:2528:            param.put("name", toVarName(name));
generators/AbstractBetterCodegen.java:2736:    public String escapeReservedWord(String name) {
generators/AbstractBetterCodegen.java:2739:            return NamePipeline.escapeReserved(name, descriptor);
generators/AbstractBetterCodegen.java:2753:        return isReservedWord(name) ? escapeReservedWord(name) : name;
generators/AbstractBetterCodegen.java:2757:     * Names an inline enum after its property, without the escape that {@link #escapeReservedWord}
generators/AbstractBetterCodegen.java:2763:    public String toEnumName(CodegenProperty property) {
generators/AbstractBetterCodegen.java:2779:        final String cased = applyVarNameCasing(sanitizeName(wire));
generators/AbstractBetterCodegen.java:2839:                ? DescriptorTypes.schemaType(schema, type, descriptor, languageSpecificPrimitives, this::toModelName)
generators/AbstractBetterCodegen.java:2862:            return toModelName(ModelUtils.getSimpleRef(schema.get$ref()));
generators/AbstractBetterCodegen.java:2887:                return toModelName(mapped);
generators/AbstractBetterCodegen.java:2893:                return toModelName(type);
generators/AbstractBetterCodegen.java:2901:            // toModelName of that name, so the reference must go through it too (a component
generators/AbstractBetterCodegen.java:2903:            return toModelName(type);
generators/AbstractBetterCodegen.java:2910:     * {@link #toModelFilename}, which takes a schema key.
generators/AbstractBetterCodegen.java:2913:        return modelFileByClass.getOrDefault(className, toModelFilename(className));
generators/AbstractBetterCodegen.java:2922:    public String toModelImport(String name) {
generators/AbstractBetterCodegen.java:2925:            return super.toModelImport(name);
generators/AbstractBetterCodegen.java:2960:    public String modelFileFolder() {
generators/AbstractBetterCodegen.java:3105:                    return ModelDescriptor.fill(raw, toModelName(ModelUtils.getSimpleRef(schema.get$ref())), literal);
generators/AbstractBetterCodegen.java:3658:                ? toModelName(ModelUtils.getSimpleRef(variant.get$ref()))
generators/AbstractBetterCodegen.java:3843:            return unionLiteral(target, value, toModelName(name));
generators/AbstractBetterCodegen.java:3851:                    toModelName(name), enumMemberName(target, (String) value, "String"));
generators/AbstractBetterCodegen.java:3887:            fields.add(new ModelDefaultField(toVarName(key), isRequired, literal));
generators/AbstractBetterCodegen.java:3895:                    ModelDescriptor.DefaultForm.MODEL_ZERO, defaultTypeReference(toModelName(name))));
generators/AbstractBetterCodegen.java:3902:        return formatModelDefault(toModelName(name), fields);
generators/AbstractBetterCodegen.java:4191:            return DescriptorTypes.modelReference(toModelName(type), descriptor, modelPackage);
generators/AbstractBetterCodegen.java:4223:            final String model = toModelName(ModelUtils.getSimpleRef(schema.get$ref()));
generators/AbstractBetterCodegen.java:4456:        currentModel = toModelName(name);
generators/AbstractBetterCodegen.java:4574:        final String modelName = toModelName(target);
generators/AbstractBetterCodegen.java:5333:            return toEnumValue(defaultValue, "String");
generators/AbstractBetterCodegen.java:5396:            fixEnumDefaultMember(prop, model);
generators/AbstractBetterCodegen.java:5465:    private void fixEnumDefaultMember(CodegenProperty prop, CodegenModel model) {
generators/AbstractBetterCodegen.java:5482:                    ? toEnumVarName(raw, prop.dataType)
generators/AbstractBetterCodegen.java:5935:    public String toApiName(String name) {
generators/AbstractBetterCodegen.java:5948:     * and finally checks {@link #getModelNameCollisionPrefix} (e.g.
generators/AbstractBetterCodegen.java:5952:    public String toModelName(String name) {
generators/AbstractBetterCodegen.java:5962:            return NamePipeline.freeForbiddenTypeName(
generators/AbstractBetterCodegen.java:6043:            files.put(toModelName(key), toModelFilename(key));
generators/AbstractBetterCodegen.java:6067:        name = sanitizeName(name);
generators/AbstractBetterCodegen.java:6087:        final String collisionPrefix = getModelNameCollisionPrefix();
generators/AbstractBetterCodegen.java:6107:    public String toVarName(String name) {
generators/AbstractBetterCodegen.java:6121:     * later model that asks, so a cached property never reaches {@code toVarName} and never claims
generators/AbstractBetterCodegen.java:6136:        copy.nameInCamelCase = org.openapitools.codegen.utils.StringUtils.camelize(
generators/AbstractBetterCodegen.java:6138:        copy.nameInPascalCase = org.openapitools.codegen.utils.StringUtils.camelize(unique);
generators/AbstractBetterCodegen.java:6161:        String result = digitLeadingFallback(sanitizeName(name));
generators/AbstractBetterCodegen.java:6166:            return escapeReservedWord(name);
generators/AbstractBetterCodegen.java:6169:            result = escapeReservedWord(result);
generators/AbstractBetterCodegen.java:6238:     * through {@link #escapeReservedWord}. The wire name is kept by the
generators/AbstractBetterCodegen.java:6241:     * @param sanitized the output of {@link #sanitizeName}
generators/AbstractBetterCodegen.java:6273:            return NamePipeline.caseField(sanitizedName, descriptor);
generators/AbstractBetterCodegen.java:6282:     * delegates to {@link #toVarName}.
generators/AbstractBetterCodegen.java:6285:    public String toParamName(String name) {
generators/AbstractBetterCodegen.java:6288:            final String sanitized = digitLeadingFallback(sanitizeName(name));
generators/AbstractBetterCodegen.java:6291:                return disambiguateInjectedArgument(escapeReservedWord(cased));
generators/AbstractBetterCodegen.java:6295:        return disambiguateInjectedArgument(toVarName(name));
generators/AbstractBetterCodegen.java:6302:     * suffixed by {@link #toParamName(String)} so the signature never has two
generators/AbstractBetterCodegen.java:6329:    public String toModelFilename(String name) {
generators/AbstractBetterCodegen.java:6331:        return fc != null ? fc.apply(toModelName(name)) : toModelName(name);
generators/AbstractBetterCodegen.java:6344:        return modelFileFolder() + File.separator + toModelFilename(modelName) + suffix;
generators/AbstractBetterCodegen.java:6350:        return outputDir + File.separator + toModelFilename(modelName) + suffix;
generators/AbstractBetterCodegen.java:6361:    public String toApiFilename(String name) {
generators/AbstractBetterCodegen.java:6363:        return fc != null ? fc.apply(toApiName(name)) : toApiName(name);
generators/AbstractBetterCodegen.java:6373:    public final String toOperationId(String operationId) {
generators/AbstractBetterCodegen.java:6378:        return formatOperationId(sanitizeName(operationId));
generators/AbstractBetterCodegen.java:6404:    protected final String formatOperationId(String sanitizedOperationId) {
generators/AbstractBetterCodegen.java:6413:        return isReservedWord(cased) ? escapeReservedWord(cased) : cased;
generators/AbstractBetterCodegen.java:6421:     * @param operationId the operation's method name as {@link #toOperationId} returned it
generators/AbstractBetterCodegen.java:6424:    protected static String operationTypeStem(final String operationId) {
generators/AbstractBetterCodegen.java:6437:    public String toEnumValue(String value, String datatype) {
generators/AbstractBetterCodegen.java:6538:     * quoted, escaped text ({@link #toEnumValue}); an integer is its whole-number text; a number is a
generators/AbstractBetterCodegen.java:6569:                return toEnumValue(value, "String");
generators/AbstractBetterCodegen.java:6789:                    if (refName.equals(toModelName(entry.getKey()))) {
generators/AbstractBetterCodegen.java:6882:    public String toEnumVarName(String value, String datatype) {
generators/AbstractBetterCodegen.java:6921:        final String sanitized = sanitizeName(value);
generators/AbstractBetterCodegen.java:6937:            return escapes ? NamePipeline.escapeReserved(cleaned, ModelDescriptor.CasingKind.ENUM_MEMBER, descriptor)
generators/AbstractBetterCodegen.java:6940:        return escapes && isReservedWord(cleaned) ? escapeReservedWord(cleaned) : cleaned;
generators/AbstractBetterCodegen.java:6973:        dedupeEnumNames(enumVars, "name");
generators/AbstractBetterCodegen.java:6992:    protected static void dedupeEnumNames(List<? extends Map<String, ?>> entries, String key) {
generators/AbstractBetterCodegen.java:7141:                dedupeEnumNames(enumVars, "name");
generators/AbstractBetterCodegen.java:7264:     * word, not final text: it goes through {@link #toEnumVarName} like a
generators/AbstractBetterCodegen.java:7271:        return toEnumVarName(supplied, "String");
generators/AbstractBetterCodegen.java:7279:     * names gives {@link #toEnumVarName}.
generators/AbstractBetterCodegen.java:7293:            return toEnumVarName(wire, datatype);
generators/AbstractBetterCodegen.java:7307:        return toEnumVarName(wire, datatype);
generators/AbstractBetterCodegen.java:7329:     * to {@link #toEnumVarName} when the property has none. The reverse of
generators/AbstractBetterCodegen.java:7346:        return toEnumVarName(wire, datatype);
generators/AbstractBetterCodegen.java:7456:     * {@link #modelFileFolder()} and {@link #apiFileFolder()}
generators/AbstractBetterCodegen.java:7460:     * Rust, Swift, PHP) override {@code modelFileFolder()} and
generators/AbstractBetterCodegen.java:7467:    // Gap 3 — toModelName pipeline declarations
generators/AbstractBetterCodegen.java:7472:     * at the start of {@link #toModelName}, before {@link #sanitizeName} runs.
generators/AbstractBetterCodegen.java:7502:    protected String getModelNameCollisionPrefix() {
generators/AbstractBetterCodegen.java:7520:    protected Set<String> sdkOwnTypeNames() {
generators/AbstractBetterCodegen.java:7568:                modelNames.add(toModelName(schemaName));
generators/AbstractBetterCodegen.java:7593:     * Every type name the SDK generates, the shared set plus {@link #sdkOwnTypeNames()}. Built once
generators/AbstractBetterCodegen.java:7601:            names.addAll(sdkOwnTypeNames());
generators/AbstractBetterCodegen.java:7649:    // Gap 4 — toVarName reserved-word hook
generators/AbstractBetterCodegen.java:7654:     * variable name should be escaped with {@link #escapeReservedWord}.
generators/AbstractBetterCodegen.java:7678:     * generated code, so {@link #toVarName} escapes it like a reserved word. The wire name is
generators/AbstractBetterCodegen.java:7729:    // Gap 6 — toEnumValue escaping declarations
generators/AbstractBetterCodegen.java:9014:        final String base = op.nickname == null ? op.operationId : op.nickname;
generators/AbstractBetterCodegen.java:9032:        final String base = op.nickname == null ? op.operationId : op.nickname;
generators/AbstractBetterCodegen.java:9225:            mapped.add(schemas.containsKey(name) ? toModelName(name) : name);
generators/AbstractBetterCodegen.java:9580:            schema.put("schemaFilename", toModelFilename(schemaName));
generators/AbstractBetterCodegen.java:9609:            final String path = toModelImport(name);
generators/AbstractBetterCodegen.java:9731:        final String pascal = NamingConvention.PASCAL_CASE.apply(operationTypeStem(opId));
generators/AbstractBetterCodegen.java:11693:            property.vendorExtensions.put("siblingDefaultEnumType", toModelName(refName));
generators/AbstractBetterCodegen.java:11694:            property.vendorExtensions.put("siblingDefaultEnumFile", toModelFilename(refName));
generators/AbstractBetterCodegen.java:12091:                entry.put("import", mapping != null ? mapping : toModelImport(name));
generators/AbstractBetterCodegen.java:12264:                    NamingConvention.PASCAL_CASE.apply(operationTypeStem(op.operationId)) + "Options";
generators/AbstractBetterCodegen.java:12365:            typeDef.put("serverTypeName", NamingConvention.PASCAL_CASE.apply(operationTypeStem(op.operationId)) + "Server");
generators/AbstractBetterCodegen.java:12433:                            dedupeEnumNames(enumVals, "name");
generators/AbstractBetterCodegen.java:12541:        return isReservedWord(groupName) ? escapeReservedWord(groupName) : groupName;
generators/AbstractBetterCodegen.java:13881:     * class, so its file is read from the class here and never through the key lookup of {@link #toModelName}.
generators/AbstractBetterCodegen.java:13899:            table.put(name, mapping != null ? mapping : toModelImport(name));
generators/AbstractBetterCodegen.java:13911:                                        model.classname + candidate.enumName, toModelImport(model.classname));
generators/AbstractBetterCodegen.java:14272:     * {@code modelPackage}, {@link #toModelFilename(String)}, and
generators/AbstractBetterCodegen.java:14539:            pipelineInput = new PipelineInput(this::sanitizeName, specialCharReplacements,
generators/AbstractBetterCodegen.java:15370:        entry.put("filename", toModelFilename(modelName));
generators/AbstractBetterCodegen.java:15525:            knownPaths.add(toModelImport(name));
generators/AbstractBetterCodegen.java:15530:            wantedPaths.add(mapping != null ? mapping : toModelImport(name));
generators/java/BetterJavaCodegen.java:1879:    protected Set<String> sdkOwnTypeNames() {
generators/python/BetterPythonCodegen.java:1378:     * Overrides the base class to skip the PascalCase camelize
generators/python/BetterPythonCodegen.java:1385:        return sanitizeName(tag);
generators/python/BetterPythonCodegen.java:2088:        schema.put("modelFileName", toModelFilename(Objects.requireNonNull((String) schema.get("schemaName"))));
generators/dart/BetterDartCodegen.java:153:     * or body parameter named like one would be declared twice, so the shared {@code toParamName}
generators/dart/BetterDartCodegen.java:650:            if (name.equals(toModelName(key))) {
generators/dart/BetterDartCodegen.java:669:            openAPI.getComponents().getSchemas().keySet().forEach(name -> registerModelFile(toModelName(name)));
generators/dart/BetterDartCodegen.java:1006:                    imp.put("filename", toModelFilename(className));
generators/dart/BetterDartCodegen.java:1208:                    final String filename = toModelFilename(className);
generators/dart/BetterDartCodegen.java:1228:                final String filename = toModelFilename(className);
generators/dart/BetterDartCodegen.java:1538:                imp.put("filename", toModelFilename(p.baseType));
generators/dart/BetterDartCodegen.java:1551:                imp.put("filename", toModelFilename(p.dataType));
generators/dart/BetterDartCodegen.java:1561:                imp.put("filename", toModelFilename(p.dataType));
generators/dart/BetterDartCodegen.java:1900:        final String path = toModelImport(classname);
generators/dart/BetterDartCodegen.java:1901:        final String file = toModelFilename(classname) + ".dart";
generators/kotlin/KotlinModelDescriptor.java:66:                .digitPrefix("_")
generators/java/JavaModelDescriptor.java:69:                .digitPrefix("_")
generators/swift/SwiftModelDescriptor.java:89:                .digitPrefix("n")
generators/php/BetterPHPCodegen.java:1039:    public String modelFileFolder() {
generators/php/BetterPHPCodegen.java:2286:            writePhpClassFile(modelFileFolder(), view.typeName(), "models/inline_enum.mustache", ctx);
generators/swift/BetterSwiftCodegen.java:881:    public String modelFileFolder() {
generators/model/ModelRenderer.java:63:            out.put(e.getKey(), new DecidedTuple(e.getKey(), NamePipeline.typeName(e.getKey(), descriptor, input),
generators/model/ModelRenderer.java:1092:        return descriptor.isReserved(words, camel) ? NamePipeline.escapeReserved(camel, descriptor) : camel;
generators/model/NamePipeline.java:136:            name = descriptor.digitPrefix() + name;
generators/model/ModelDecisions.java:89:            typeBases.add(NamePipeline.typeName(rawTypeName(id, graph.models().get(id), descriptor), descriptor, input));
generators/model/ModelDecisions.java:91:        List<String> uniqueTypes = NamePipeline.uniqueTypes(typeBases);
generators/model/ModelDecisions.java:101:            List<String> unique = NamePipeline.resolveInOrder(bases, descriptor, false);
generators/model/ModelDecisions.java:111:            fileCandidates.put(id.key(), NamePipeline.apply(raw, CasingKind.FILE,
generators/model/ModelDecisions.java:114:        Map<String, String> resolvedFiles = NamePipeline.resolveCollisions(fileCandidates, descriptor,
generators/model/ModelDecisions.java:143:                    bases.add(NamePipeline.fieldName(f.wireName(), descriptor, input));
generators/model/ModelDecisions.java:157:                    composed.add(NamePipeline.fieldName(name, descriptor, input));
generators/model/ModelDecisions.java:163:                fieldNames.put(id, NamePipeline.resolveFields(bases, inherited, composed, descriptor));
generators/model/ModelDecisions.java:166:                memberNames.put(id, NamePipeline.enumMembers(en.members(), en.numeric(), descriptor, input));
generators/model/ModelDecisions.java:175:                        bases.add(NamePipeline.apply(v.wireName(), CasingKind.TYPE,
generators/model/ModelDecisions.java:179:                variantNames.put(id, NamePipeline.resolveInOrder(bases, descriptor, false));
generators/model/ModelDecisions.java:210:        return NamePipeline.apply(whole, CasingKind.TYPE, descriptor, key);
generators/model/ModelDecisions.java:258:            return capitalize(key.substring(0, hash).replace('.', '_')) + capitalize(location)
generators/model/ModelDecisions.java:264:    private static String capitalize(String s) {
generators/csharp/BetterCSharpCodegen.java:183:                names.add(toModelName(key));
generators/csharp/BetterCSharpCodegen.java:957:    public String toModelName(final String name) {
generators/csharp/BetterCSharpCodegen.java:959:        return tuple == null ? super.toModelName(name) : tuple.typeText();
generators/csharp/BetterCSharpCodegen.java:1493:                    + toApiFilename(tag)
generators/node/NodeModelDescriptor.java:58:            .digitPrefix(MODEL_PREFIX)
generators/ruby/RubyModelDescriptor.java:38:     * keyword (see {@link BetterRubyCodegen#toParamName}).
generators/ruby/RubyModelDescriptor.java:95:                .digitPrefix("n")
generators/node/BetterNodeCodegen.java:669:     * the shared {@code toParamName} suffixes it with {@code Param} (F1055).
generators/node/BetterNodeCodegen.java:2084:            header.put("fieldName", toParamName(String.valueOf(header.get("wireName"))));
generators/node/BetterNodeCodegen.java:2482:         * through toModelName again would look it up as a new schema name and number it. */
generators/model/ModelDescriptor.java:432:    private final String digitPrefix;
generators/model/ModelDescriptor.java:674:        this.digitPrefix = b.digitPrefix;
generators/model/ModelDescriptor.java:1144:    public String digitPrefix() {
generators/model/ModelDescriptor.java:1145:        return digitPrefix;
generators/model/ModelDescriptor.java:2435:        private String digitPrefix = "_";
generators/model/ModelDescriptor.java:2836:        public Builder digitPrefix(String prefix) {
generators/model/ModelDescriptor.java:2837:            this.digitPrefix = prefix;
generators/model/ModelDescriptor.java:3733:            requireText(digitPrefix, "digitPrefix");
generators/ruby/BetterRubyCodegen.java:1058:    public String modelFileFolder() {
generators/ruby/BetterRubyCodegen.java:1112:    public String toApiFilename(String name) {
generators/ruby/BetterRubyCodegen.java:1113:        return toZeitwerkFilename(toApiName(name));
generators/ruby/BetterRubyCodegen.java:1152:     * {@code toParamName} suffixes it (F1055). The wire name is unaffected: it
generators/ruby/BetterRubyCodegen.java:1176:    public String toParamName(String name) {
generators/ruby/BetterRubyCodegen.java:1177:        final String paramName = super.toParamName(name);
generators/ruby/BetterRubyCodegen.java:1178:        return isReservedWord(paramName) ? escapeReservedWord(paramName) : paramName;
generators/ruby/BetterRubyCodegen.java:2239:    protected Set<String> sdkOwnTypeNames() {
```

## 2. Casing calls

Every use of a casing constant or `StringUtils` case helper, including the definitions in `NamingConvention`.

```
generators/go/GoModelDescriptor.java:84:                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
generators/go/GoModelDescriptor.java:86:                .casing(CasingKind.FIELD, NamingConvention.PASCAL_CASE)
generators/go/GoModelDescriptor.java:87:                .casing(CasingKind.ENUM_MEMBER, NamingConvention.PASCAL_CASE)
generators/go/GoModelDescriptor.java:88:                .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
generators/go/BetterGoCodegen.java:225:        return NamingConvention.PASCAL_CASE;
generators/go/BetterGoCodegen.java:231:        return NamingConvention.CAMEL_CASE;
generators/go/BetterGoCodegen.java:325:                                                NamingConvention.PASCAL_CASE.apply(
generators/go/BetterGoCodegen.java:361:        final String clientClassFile = NamingConvention.SNAKE_CASE.apply(clientClassName);
generators/go/BetterGoCodegen.java:901:        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
generators/go/BetterGoCodegen.java:1069:        credentialScheme.put("fieldName", goIdentifier(NamingConvention.PASCAL_CASE.apply(spec.schemeName())));
generators/go/BetterGoCodegen.java:1257:                    "ApiKeyLocation" + NamingConvention.PASCAL_CASE.apply(spec.keyIn() != null ? spec.keyIn().toLowerCase(Locale.ROOT) : "header"));
generators/go/BetterGoCodegen.java:1541:                    NamingConvention.SNAKE_CASE.apply(className) + ".go").toString();
generators/go/BetterGoCodegen.java:1911:        return goIdentifier(NamingConvention.PASCAL_CASE.apply(paramName));
generators/python/BetterPythonCodegen.java:217:        return NamingConvention.SNAKE_CASE;
generators/python/BetterPythonCodegen.java:798:        String snake = NamingConvention.SNAKE_CASE.apply(schemeId).replaceAll("[^A-Za-z0-9_]", "_");
generators/python/BetterPythonCodegen.java:923:                "envPrefix", NamingConvention.SNAKE_CASE.apply(distributionName).toUpperCase(Locale.ROOT));
generators/python/BetterPythonCodegen.java:958:        final String clientClassFile = NamingConvention.SNAKE_CASE.apply(clientClassName);
generators/python/BetterPythonCodegen.java:1636:        entry.put("module", packageName + ".auth.oauth." + NamingConvention.SNAKE_CASE.apply(className));
generators/python/BetterPythonCodegen.java:1670:                + NamingConvention.SNAKE_CASE.apply(className));
generators/python/BetterPythonCodegen.java:1695:                + NamingConvention.SNAKE_CASE.apply(className));
generators/python/BetterPythonCodegen.java:1738:        final String stem = PYTHON_MODULE_LOOKUP.getOrDefault(bc, NamingConvention.SNAKE_CASE.apply(bc));
generators/python/BetterPythonCodegen.java:1768:            final String snake = NamingConvention.SNAKE_CASE.apply(name);
generators/python/BetterPythonCodegen.java:2071:                        NamingConvention.SNAKE_CASE.apply(className) + ".py")
generators/python/BetterPythonCodegen.java:2081:        schema.put("classFileName", NamingConvention.SNAKE_CASE.apply(className));
generators/python/BetterPythonCodegen.java:2087:                        : packageName + ".errors." + NamingConvention.SNAKE_CASE.apply(parentClassName));
generators/python/BetterPythonCodegen.java:2094:        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
generators/python/BetterPythonCodegen.java:2145:            export.put("moduleName", NamingConvention.SNAKE_CASE.apply(className));
generators/python/BetterPythonCodegen.java:2151:            export.put("moduleName", NamingConvention.SNAKE_CASE.apply(className));
generators/AbstractBetterCodegen.java:831:        return descriptor == null || descriptor.casing(ModelDescriptor.CasingKind.FILE) == NamingConvention.PASCAL_CASE
generators/AbstractBetterCodegen.java:1161:        additionalProperties.put("errorPrefixSnake", NamingConvention.SNAKE_CASE.apply(errorPrefix));
generators/AbstractBetterCodegen.java:1162:        additionalProperties.put("errorPrefixKebab", NamingConvention.KEBAB_CASE.apply(errorPrefix));
generators/AbstractBetterCodegen.java:1792:        return PASCAL_STEM_LOOKUP.getOrDefault(stem, NamingConvention.PASCAL_CASE.apply(stem))
generators/AbstractBetterCodegen.java:2121:                schemeName, NamingConvention.PASCAL_CASE.apply(schemeName), scheme, warn);
generators/AbstractBetterCodegen.java:2156:        final String base = NamingConvention.PASCAL_CASE.apply(schemeName);
generators/AbstractBetterCodegen.java:2185:                    NamingConvention.UPPER_SNAKE_CASE.apply(scheme.getIn().toString());
generators/AbstractBetterCodegen.java:2473:            final String stem = NamingConvention.SNAKE_CASE.apply(
generators/AbstractBetterCodegen.java:3804:                NamingConvention.SNAKE_CASE.apply(variant));
generators/AbstractBetterCodegen.java:5939:        return NamingConvention.PASCAL_CASE.apply(name) + "Api";
generators/AbstractBetterCodegen.java:6074:        String cased = NamingConvention.PASCAL_CASE.apply(name);
generators/AbstractBetterCodegen.java:9579:            schema.put("classFilename", NamingConvention.SNAKE_CASE.apply(className));
generators/AbstractBetterCodegen.java:9581:            schema.put("parentFilename", NamingConvention.SNAKE_CASE.apply(parentClassName));
generators/AbstractBetterCodegen.java:9731:        final String pascal = NamingConvention.PASCAL_CASE.apply(operationTypeStem(opId));
generators/AbstractBetterCodegen.java:9855:                            "namePascal", NamingConvention.PASCAL_CASE.apply(am.name));
generators/AbstractBetterCodegen.java:9943:                        "pascalName", accessorName(NamingConvention.PASCAL_CASE.apply(p.paramName)));
generators/AbstractBetterCodegen.java:12264:                    NamingConvention.PASCAL_CASE.apply(operationTypeStem(op.operationId)) + "Options";
generators/AbstractBetterCodegen.java:12365:            typeDef.put("serverTypeName", NamingConvention.PASCAL_CASE.apply(operationTypeStem(op.operationId)) + "Server");
generators/AbstractBetterCodegen.java:12374:                        plainTypeNames.add(NamingConvention.PASCAL_CASE.apply(v.name));
generators/AbstractBetterCodegen.java:12390:                variant.put("variantNameLower", NamingConvention.CAMEL_CASE.apply(variantName));
generators/AbstractBetterCodegen.java:12408:                        final String pascalName = NamingConvention.PASCAL_CASE.apply(v.name);
generators/AbstractBetterCodegen.java:12410:                        varMap.put("camelName", NamingConvention.CAMEL_CASE.apply(v.name));
generators/AbstractBetterCodegen.java:12412:                        varMap.put("snakeName", NamingConvention.SNAKE_CASE.apply(v.name));
generators/AbstractBetterCodegen.java:12481:                        : NamingConvention.PASCAL_CASE.apply(
generators/AbstractBetterCodegen.java:12512:        final String name = NamingConvention.UPPER_SNAKE_CASE.apply(cleaned);
generators/AbstractBetterCodegen.java:13184:                    entry.put("paramName", NamingConvention.CAMEL_CASE.apply(schemeId));
generators/AbstractBetterCodegen.java:13266:            scheme.put("paramName", NamingConvention.CAMEL_CASE.apply(entry.getKey()));
generators/elixir/ElixirModelDescriptor.java:39:                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
generators/elixir/ElixirModelDescriptor.java:40:                .casing(CasingKind.FIELD, NamingConvention.SNAKE_CASE)
generators/elixir/ElixirModelDescriptor.java:41:                .casing(CasingKind.ENUM_MEMBER, NamingConvention.SNAKE_CASE)
generators/elixir/ElixirModelDescriptor.java:42:                .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
generators/elixir/BetterElixirCodegen.java:130:            header.put("name", NamingConvention.SNAKE_CASE.apply(String.valueOf(row.get("varName"))));
generators/elixir/BetterElixirCodegen.java:150:                context.put("uses" + NamingConvention.PASCAL_CASE.apply(parserKind), true);
generators/elixir/BetterElixirCodegen.java:159:                NamingConvention.SNAKE_CASE.apply(className) + ".ex").toString();
generators/elixir/BetterElixirCodegen.java:428:        return NamingConvention.SNAKE_CASE;
generators/elixir/BetterElixirCodegen.java:702:        final String clientClassFile = NamingConvention.SNAKE_CASE.apply(clientClassName);
generators/elixir/BetterElixirCodegen.java:994:            param.put("name", NamingConvention.SNAKE_CASE.apply(p.paramName));
generators/elixir/BetterElixirCodegen.java:1054:        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
generators/elixir/BetterElixirCodegen.java:1170:            param.put("name", NamingConvention.SNAKE_CASE.apply(name));
generators/elixir/BetterElixirCodegen.java:1353:                                writer.write(NamingConvention.SNAKE_CASE.apply(fragment.execute())))
generators/python/PythonModelDescriptor.java:49:            .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
generators/python/PythonModelDescriptor.java:50:            .casing(CasingKind.FIELD, NamingConvention.SNAKE_CASE)
generators/python/PythonModelDescriptor.java:51:            .casing(CasingKind.ENUM_MEMBER, NamingConvention.UPPER_SNAKE_CASE)
generators/python/PythonModelDescriptor.java:52:            .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
generators/dart/DartModelDescriptor.java:46:            .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
generators/dart/DartModelDescriptor.java:47:            .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
generators/dart/DartModelDescriptor.java:48:            .casing(CasingKind.ENUM_MEMBER, NamingConvention.CAMEL_CASE)
generators/dart/DartModelDescriptor.java:49:            .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
generators/dart/BetterDartCodegen.java:195:        return NamingConvention.CAMEL_CASE;
generators/dart/BetterDartCodegen.java:362:        final String clientClassFile = NamingConvention.SNAKE_CASE.apply(clientClassName);
generators/dart/BetterDartCodegen.java:727:            entry.put("paramName", NamingConvention.CAMEL_CASE.apply(name));
generators/dart/BetterDartCodegen.java:979:                                entry.put("classFilename", NamingConvention.SNAKE_CASE.apply(name));
generators/dart/BetterDartCodegen.java:1289:            final String loc = NamingConvention.CAMEL_CASE.apply(
generators/dart/BetterDartCodegen.java:1609:                        + NamingConvention.SNAKE_CASE.apply(getAuthenticatorTypeName())
generators/dart/BetterDartCodegen.java:1623:        return Path.of(getOutputDir(), "lib", "src", "errors", NamingConvention.SNAKE_CASE.apply(className) + ".dart")
generators/dart/BetterDartCodegen.java:1630:        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
generators/dart/BetterDartCodegen.java:1742:            fileNames.add(NamingConvention.SNAKE_CASE.apply(className));
generators/dart/BetterDartCodegen.java:1745:            fileNames.add(NamingConvention.SNAKE_CASE.apply(className));
generators/rust/RustModelDescriptor.java:45:                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
generators/rust/RustModelDescriptor.java:46:                .casing(CasingKind.FIELD, NamingConvention.SNAKE_CASE)
generators/rust/RustModelDescriptor.java:47:                .casing(CasingKind.ENUM_MEMBER, NamingConvention.PASCAL_CASE)
generators/rust/RustModelDescriptor.java:48:                .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
generators/rust/BetterRustCodegen.java:179:        return NamingConvention.SNAKE_CASE;
generators/rust/BetterRustCodegen.java:210:                NamingConvention.SNAKE_CASE
generators/rust/BetterRustCodegen.java:253:        final String clientClassFile = NamingConvention.SNAKE_CASE.apply(clientClassName);
generators/rust/BetterRustCodegen.java:1036:            final String loc = "ApiKeyLocation::" + NamingConvention.PASCAL_CASE.apply(
generators/rust/BetterRustCodegen.java:1134:                NamingConvention.SNAKE_CASE.apply(
generators/rust/BetterRustCodegen.java:1139:        entry.put("fieldName", NamingConvention.SNAKE_CASE.apply(spec.schemeName()));
generators/rust/BetterRustCodegen.java:1270:            param.put("name", NamingConvention.SNAKE_CASE.apply(p.paramName));
generators/rust/BetterRustCodegen.java:1427:        return Path.of(getOutputDir(), "src", "errors", NamingConvention.SNAKE_CASE.apply(className) + ".rs")
generators/rust/BetterRustCodegen.java:1455:                            NamingConvention.SNAKE_CASE.apply(Objects.requireNonNull((String) row.get("className"))));
generators/rust/BetterRustCodegen.java:1697:        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
generators/rust/BetterRustCodegen.java:1721:        final String modName = NamingConvention.SNAKE_CASE.apply(className);
generators/rust/BetterRustCodegen.java:1785:            modNames.add(NamingConvention.SNAKE_CASE.apply(className));
generators/java/JavaModelDescriptor.java:57:                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
generators/java/JavaModelDescriptor.java:58:                .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
generators/java/JavaModelDescriptor.java:59:                .casing(CasingKind.ENUM_MEMBER, NamingConvention.UPPER_SNAKE_CASE)
generators/java/JavaModelDescriptor.java:60:                .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
generators/java/BetterJavaCodegen.java:601:        return NamingConvention.CAMEL_CASE;
generators/kotlin/KotlinModelDescriptor.java:56:                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
generators/kotlin/KotlinModelDescriptor.java:57:                .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
generators/kotlin/KotlinModelDescriptor.java:58:                .casing(CasingKind.ENUM_MEMBER, NamingConvention.UPPER_SNAKE_CASE)
generators/kotlin/KotlinModelDescriptor.java:59:                .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
generators/kotlin/BetterKotlinCodegen.java:164:        return NamingConvention.CAMEL_CASE;
generators/php/PhpModelDescriptor.java:49:                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
generators/php/PhpModelDescriptor.java:50:                .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
generators/php/PhpModelDescriptor.java:51:                .casing(CasingKind.ENUM_MEMBER, NamingConvention.UPPER_SNAKE_CASE)
generators/php/PhpModelDescriptor.java:52:                .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
generators/php/BetterPHPCodegen.java:183:                String param = NamingConvention.CAMEL_CASE.apply(entry.getKey());
generators/php/BetterPHPCodegen.java:270:        return NamingConvention.CAMEL_CASE;
generators/swift/SwiftModelDescriptor.java:62:                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
generators/swift/SwiftModelDescriptor.java:63:                .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
generators/swift/SwiftModelDescriptor.java:64:                .casing(CasingKind.ENUM_MEMBER, NamingConvention.CAMEL_CASE)
generators/swift/SwiftModelDescriptor.java:65:                .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
generators/swift/BetterSwiftCodegen.java:618:        return NamingConvention.CAMEL_CASE;
generators/swift/BetterSwiftCodegen.java:1338:            final String location = "." + NamingConvention.CAMEL_CASE.apply(
generators/model/ModelInvariants.java:97:                && d.casing(ModelDescriptor.CasingKind.FILE) == io.github.mridang.codegen.generators.NamingConvention.KEBAB_CASE;
generators/model/ModelRenderer.java:743:        return new DecidedModel.Field(name, argName(name), NamingConvention.CAMEL_CASE.apply(name), f.wireName(), type, fieldValueType(owner, index, f),
generators/model/ModelRenderer.java:1089:        String camel = NamingConvention.CAMEL_CASE.apply(name);
generators/model/NamePipeline.java:45:                convention == NamingConvention.KEBAB_CASE, false, null);
generators/model/NamePipeline.java:61:                descriptor.casing(kind) == NamingConvention.KEBAB_CASE, typeLike, kind);
generators/csharp/BetterCSharpCodegen.java:192:        return NamingConvention.PASCAL_CASE;
generators/csharp/BetterCSharpCodegen.java:219:        return NamingConvention.CAMEL_CASE;
generators/csharp/BetterCSharpCodegen.java:739:            final String loc = NamingConvention.PASCAL_CASE.apply(
generators/csharp/BetterCSharpCodegen.java:935:                final String arg = NamingConvention.CAMEL_CASE.apply(entry.getKey());
generators/csharp/BetterCSharpCodegen.java:994:            param.put("pascalParamName", accessorName(NamingConvention.PASCAL_CASE.apply(p.paramName)));
generators/csharp/BetterCSharpCodegen.java:1170:            row.put("propertyName", NamingConvention.PASCAL_CASE.apply(String.valueOf(source.get("varName"))));
generators/csharp/BetterCSharpCodegen.java:1222:            p.put("csRequestParamPascal", NamingConvention.PASCAL_CASE.apply(String.valueOf(p.get("requestParamName"))));
generators/csharp/CSharpModelDescriptor.java:35:            .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
generators/csharp/CSharpModelDescriptor.java:36:            .casing(CasingKind.FIELD, NamingConvention.PASCAL_CASE)
generators/csharp/CSharpModelDescriptor.java:37:            .casing(CasingKind.ENUM_MEMBER, NamingConvention.PASCAL_CASE)
generators/csharp/CSharpModelDescriptor.java:38:            .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
generators/node/NodeModelDescriptor.java:46:            .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
generators/node/NodeModelDescriptor.java:47:            .casing(CasingKind.FIELD, NamingConvention.IDENTITY)
generators/node/NodeModelDescriptor.java:48:            .casing(CasingKind.ENUM_MEMBER, NamingConvention.PASCAL_CASE)
generators/node/NodeModelDescriptor.java:49:            .casing(CasingKind.FILE, NamingConvention.KEBAB_CASE)
generators/ruby/RubyModelDescriptor.java:84:                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
generators/ruby/RubyModelDescriptor.java:85:                .casing(CasingKind.FIELD, NamingConvention.SNAKE_CASE)
generators/ruby/RubyModelDescriptor.java:86:                .casing(CasingKind.ENUM_MEMBER, NamingConvention.UPPER_SNAKE_CASE)
generators/ruby/RubyModelDescriptor.java:87:                .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
generators/node/BetterNodeCodegen.java:67:        return Path.of(outputFolder, "src", "errors", NamingConvention.KEBAB_CASE.apply(className) + ".ts")
generators/node/BetterNodeCodegen.java:76:                NamingConvention.KEBAB_CASE.apply(Objects.requireNonNull((String) schema.get("className"))));
generators/node/BetterNodeCodegen.java:79:                NamingConvention.KEBAB_CASE.apply(Objects.requireNonNull((String) schema.get("parentClassName"))));
generators/node/BetterNodeCodegen.java:155:        return NamingConvention.CAMEL_CASE;
generators/node/BetterNodeCodegen.java:182:        return NamingConvention.CAMEL_CASE;
generators/node/BetterNodeCodegen.java:197:                ? NamingConvention.CAMEL_CASE.apply("api")
generators/node/BetterNodeCodegen.java:198:                : NamingConvention.CAMEL_CASE.apply(name);
generators/node/BetterNodeCodegen.java:748:                                    NamingConvention.PASCAL_CASE.apply(
generators/node/BetterNodeCodegen.java:1272:        final String pascal = NamingConvention.PASCAL_CASE.apply(
generators/node/BetterNodeCodegen.java:1637:        final String stem = NamingConvention.SNAKE_CASE.apply(className).replace('_', '-');
generators/node/BetterNodeCodegen.java:2017:        final String fileName = NamingConvention.KEBAB_CASE.apply(optionsClassName);
generators/node/BetterNodeCodegen.java:2102:        final String fileName = NamingConvention.KEBAB_CASE.apply(className);
generators/node/BetterNodeCodegen.java:2133:            export.put("fileName", NamingConvention.KEBAB_CASE.apply(className));
generators/node/BetterNodeCodegen.java:2210:            final String name = NamingConvention.PASCAL_CASE.apply(op.operationId) + param.enumName;
generators/ruby/BetterRubyCodegen.java:164:        return NamingConvention.SNAKE_CASE;
generators/ruby/BetterRubyCodegen.java:234:                .orElseGet(() -> NamingConvention.SNAKE_CASE.apply(
generators/ruby/BetterRubyCodegen.java:236:        final String modulePath = NamingConvention.SNAKE_CASE.apply(
generators/ruby/BetterRubyCodegen.java:400:            final String base = NamingConvention.SNAKE_CASE.apply(String.valueOf(scheme.get("schemeId")));
generators/ruby/BetterRubyCodegen.java:419:                        .orElseGet(() -> NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("[^\\w]+", "")));
generators/ruby/BetterRubyCodegen.java:469:        final String apiErrorParentFile = NamingConvention.SNAKE_CASE.apply(parentSimpleName);
generators/ruby/BetterRubyCodegen.java:514:        final String modulePath = NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
generators/ruby/BetterRubyCodegen.java:526:        final String clientClassFile = NamingConvention.SNAKE_CASE.apply(clientClassName);
generators/ruby/BetterRubyCodegen.java:863:                NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
generators/ruby/BetterRubyCodegen.java:864:        final String fileName = NamingConvention.SNAKE_CASE.apply(className);
generators/ruby/BetterRubyCodegen.java:1063:                        NamingConvention.SNAKE_CASE.apply(path),
generators/ruby/BetterRubyCodegen.java:1078:                        NamingConvention.SNAKE_CASE.apply(path),
generators/ruby/BetterRubyCodegen.java:1207:                        (fragment, writer) -> writer.write(NamingConvention.SNAKE_CASE.apply(fragment.execute())))
generators/ruby/BetterRubyCodegen.java:1389:                NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
generators/ruby/BetterRubyCodegen.java:1449:            entry.put("deviceFile", NamingConvention.SNAKE_CASE.apply(String.valueOf(ctx.get("className"))));
generators/ruby/BetterRubyCodegen.java:1475:                    NamingConvention.SNAKE_CASE.apply(String.valueOf(row.get("field"))),
generators/ruby/BetterRubyCodegen.java:1753:        return NamingConvention.SNAKE_CASE.apply(name);
generators/ruby/BetterRubyCodegen.java:1804:                final String modelFile = NamingConvention.SNAKE_CASE.apply(p.baseType);
generators/ruby/BetterRubyCodegen.java:1810:                final String modelFile = NamingConvention.SNAKE_CASE.apply(p.items.baseType);
generators/ruby/BetterRubyCodegen.java:1822:                final String modelFile = NamingConvention.SNAKE_CASE.apply(p.dataType);
generators/ruby/BetterRubyCodegen.java:1978:                NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
generators/ruby/BetterRubyCodegen.java:1979:        final String rbsFileName = NamingConvention.SNAKE_CASE.apply(className);
generators/ruby/BetterRubyCodegen.java:2013:                NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
generators/ruby/BetterRubyCodegen.java:2019:                        NamingConvention.SNAKE_CASE.apply(className) + ".rb")
generators/ruby/BetterRubyCodegen.java:2027:                NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
generators/ruby/BetterRubyCodegen.java:2028:        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
generators/ruby/BetterRubyCodegen.java:2038:                NamingConvention.SNAKE_CASE.apply(moduleName.replaceAll("::", "/"));
generators/ruby/BetterRubyCodegen.java:2039:        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
```

## 3. Template casing lambdas

Counted per template directory, then per occurrence.

```
     25 elixir/models
     19 dart
     16 ruby/models
     11 ruby
     10 elixir
      8 rust/models
      7 elixir/test
      3 ruby/api
      3 php
      3 dart/models
      2 go/models
      2 go
      2 csharp
      1 rust
      1 python
      1 kotlin
      1 elixir/auth
```

```
templates/go/skills.mustache:322:{{#lambda.camelcase
templates/go/skills.mustache:617:{{#lambda.camelcase
templates/go/models/model.mustache:385:{{#lambda.ctorParam
templates/go/models/model.mustache:394:{{#lambda.ctorParam
templates/python/readme.mustache:326:{{#lambda.snakecase
templates/elixir/client.mustache:40:{{#lambda.elixirSnake
templates/elixir/client.mustache:60:{{#lambda.elixirSnake
templates/elixir/client.mustache:97:{{#lambda.elixirSnake
templates/elixir/client.mustache:117:{{#lambda.elixirSnake
templates/elixir/test/client_test.mustache:381:{{#lambda.elixirSnake
templates/elixir/test/client_test.mustache:406:{{#lambda.elixirSnake
templates/elixir/test/client_test.mustache:409:{{#lambda.elixirSnake
templates/elixir/test/client_test.mustache:478:{{#lambda.elixirSnake
templates/elixir/test/client_test.mustache:486:{{#lambda.elixirSnake
templates/elixir/test/client_test.mustache:738:{{#lambda.elixirSnake
templates/elixir/test/client_test.mustache:771:{{#lambda.elixirSnake
templates/elixir/readme.mustache:291:{{#lambda.elixirSnake
templates/elixir/readme.mustache:296:{{#lambda.elixirSnake
templates/elixir/readme.mustache:310:{{#lambda.elixirSnake
templates/elixir/skills.mustache:496:{{#lambda.elixirSnake
templates/elixir/skills.mustache:501:{{#lambda.elixirSnake
templates/elixir/skills.mustache:515:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:134:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:135:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:137:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:143:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:144:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:144:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:145:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:148:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:149:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:149:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:150:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:151:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:335:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:336:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:338:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:344:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:345:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:345:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:346:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:349:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:350:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:350:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:351:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:352:{{#lambda.elixirSnake
templates/elixir/models/model.mustache:690:{{#lambda.elixirEnumWire
templates/elixir/auth/scheme_authenticator.mustache:19:{{#lambda.elixirSnake
templates/dart/union_variant_values.mustache:3:{{#lambda.camelcase
templates/dart/union_variant_values.mustache:6:{{#lambda.pascalcase
templates/dart/union_variant_values.mustache:9:{{#lambda.pascalcase
templates/dart/union_variant_values.mustache:12:{{#lambda.camelcase
templates/dart/union_variant_values.mustache:15:{{#lambda.pascalcase
templates/dart/union_variant_values.mustache:18:{{#lambda.pascalcase
templates/dart/union_variant.mustache:3:{{#lambda.camelcase
templates/dart/union_variant.mustache:6:{{#lambda.pascalcase
templates/dart/union_variant.mustache:9:{{#lambda.pascalcase
templates/dart/union_variant.mustache:15:{{#lambda.camelcase
templates/dart/union_variant.mustache:18:{{#lambda.pascalcase
templates/dart/union_variant.mustache:21:{{#lambda.pascalcase
templates/dart/constraint_validator.mustache:45:{{#lambda.camelcase
templates/dart/constraint_validator.mustache:45:{{#lambda.pascalcase
templates/dart/constraint_validator.mustache:75:{{#lambda.camelcase
templates/dart/constraint_validator.mustache:75:{{#lambda.pascalcase
templates/dart/client.mustache:178:{{#lambda.uppercase
templates/dart/tuple_model.mustache:19:{{#lambda.camelcase
templates/dart/tuple_model.mustache:31:{{#lambda.camelcase
templates/dart/models/decode.mustache:1:{{#lambda.camelcase
templates/dart/models/read.mustache:1:{{#lambda.camelcase
templates/dart/models/encode_open.mustache:1:{{#lambda.camelcase
templates/rust/model_field_serde.mustache:19:{{#lambda.unraw
templates/rust/models/model.mustache:46:{{#lambda.unraw
templates/rust/models/model.mustache:66:{{#lambda.unraw
templates/rust/models/model.mustache:136:{{#lambda.unraw
templates/rust/models/model.mustache:249:{{#lambda.unraw
templates/rust/models/model.mustache:581:{{#lambda.snakecase
templates/rust/models/model.mustache:601:{{#lambda.snakecase
templates/rust/models/model.mustache:617:{{#lambda.snakecase
templates/rust/models/model.mustache:643:{{#lambda.snakecase
templates/kotlin/build_gradle.mustache:20:{{#lambda.kotlinDollar
templates/php/skills.mustache:8:{{#lambda.lowercase
templates/php/readme.mustache:65:{{#lambda.lowercase
templates/php/readme.mustache:501:{{#lambda.lowercase
templates/csharp/constraint_validator.mustache:51:{{#lambda.camelcase
templates/csharp/constraint_validator.mustache:53:{{#lambda.camelcase
templates/ruby/infrastructure_rbs.mustache:896:{{#lambda.uppercase
templates/ruby/infrastructure_rbs.mustache:896:{{#lambda.rubySnake
templates/ruby/infrastructure_rbs.mustache:909:{{#lambda.rubySnake
templates/ruby/constraint_validator.mustache:29:{{#lambda.uppercase
templates/ruby/constraint_validator.mustache:29:{{#lambda.rubySnake
templates/ruby/constraint_validator.mustache:55:{{#lambda.rubySnake
templates/ruby/constraint_validator.mustache:65:{{#lambda.rubySnake
templates/ruby/constraint_validator.mustache:78:{{#lambda.uppercase
templates/ruby/constraint_validator.mustache:78:{{#lambda.rubySnake
templates/ruby/constraint_validator.mustache:164:{{#lambda.rubySnake
templates/ruby/gem.mustache:47:{{#lambda.rubySnake
templates/ruby/api/api.mustache:25:{{#lambda.rubyConst
templates/ruby/api/api.mustache:47:{{#lambda.rubyConst
templates/ruby/models/model_rbs.mustache:21:{{#lambda.rubySnake
templates/ruby/models/model_rbs.mustache:22:{{#lambda.rubySnake
templates/ruby/models/model_rbs.mustache:23:{{#lambda.rubySnake
templates/ruby/models/model_rbs.mustache:51:{{#lambda.rubySnake
templates/ruby/models/model_rbs.mustache:52:{{#lambda.rubySnake
templates/ruby/models/model_rbs.mustache:53:{{#lambda.rubySnake
templates/ruby/api/api_rbs.mustache:12:{{#lambda.rubyConst
templates/ruby/models/model.mustache:14:{{#lambda.rubySnake
templates/ruby/models/model.mustache:17:{{#lambda.rubySnake
templates/ruby/models/model.mustache:94:{{#lambda.noSpaces
templates/ruby/models/model.mustache:163:{{#lambda.rubySnake
templates/ruby/models/model.mustache:171:{{#lambda.rubySnake
templates/ruby/models/model.mustache:181:{{#lambda.rubySnake
templates/ruby/models/model.mustache:324:{{#lambda.noSpaces
templates/ruby/models/model.mustache:354:{{#lambda.rubySnake
templates/ruby/models/model.mustache:362:{{#lambda.rubySnake
templates/ruby/models/model.mustache:372:{{#lambda.rubySnake
```

