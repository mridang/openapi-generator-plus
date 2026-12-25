package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.csharp.CSharpModelDescriptor;
import io.github.mridang.codegen.generators.elixir.ElixirModelDescriptor;
import io.github.mridang.codegen.generators.go.GoModelDescriptor;
import io.github.mridang.codegen.generators.kotlin.KotlinModelDescriptor;
import io.github.mridang.codegen.generators.node.NodeModelDescriptor;
import io.github.mridang.codegen.generators.python.PythonModelDescriptor;
import io.github.mridang.codegen.generators.ruby.RubyModelDescriptor;
import io.github.mridang.codegen.generators.rust.RustModelDescriptor;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class CodeNamesTest {

    private static CodeNames names(ModelDescriptor descriptor) {
        return new CodeNames(descriptor, PipelineInput.DEFAULT::sanitize, () -> PipelineInput.DEFAULT);
    }

    @Test
    void aDeclaredInlineEnumIsNamedThroughItsOwnerOnlyOnce() {
        assertAll(
                () -> assertEquals("Defaults::ModesEnum",
                        names(RubyModelDescriptor.DESCRIPTOR).declaredInlineEnumType("Defaults", "Defaults::ModesEnum")),
                () -> assertEquals("ModesEnum",
                        names(KotlinModelDescriptor.DESCRIPTOR).declaredInlineEnumType("Defaults", "ModesEnum")),
                () -> assertEquals("Defaults.ModesEnum",
                        names(CSharpModelDescriptor.DESCRIPTOR).declaredInlineEnumType("Defaults", "ModesEnum")));
    }

    @Test
    void aSchemaErrorClassIsTheModelNameAndTheSuffix() {
        assertEquals("MissingException", CodeNames.schemaErrorClassName("Missing", "Exception", Set.of()));
    }

    @Test
    void aSchemaErrorClassNamedLikeAnSdkErrorTakesModelUntilItIsFree() {
        assertEquals("NetworkModelException",
                CodeNames.schemaErrorClassName("Network", "Exception", Set.of("NetworkException")));
        assertEquals("NetworkModelModelException", CodeNames.schemaErrorClassName(
                "Network", "Exception", Set.of("NetworkException", "NetworkModelException")));
    }

    @Test
    void anInlineEnumOfASnakeCaseFieldIsNamedInPascalCase() {
        CodeNames names = new CodeNames(RubyModelDescriptor.DESCRIPTOR, PipelineInput.DEFAULT::sanitize,
                () -> PipelineInput.DEFAULT);
        assertEquals("ActionTypeEnum", names.enumTypeName("action_type", "action_type", "ActionType"));
        assertEquals("StatusEnum", names.enumTypeName("status", "status", "Status"));
    }

    @Test
    void aReservedMethodNameTakesThePrefixOfItsLanguage() {
        assertEquals("call_end", names(RubyModelDescriptor.DESCRIPTOR).methodName("end"));
    }

    @Test
    void aReservedMethodNameTakesTheSuffixOfItsLanguage() {
        assertEquals("whenValue", names(KotlinModelDescriptor.DESCRIPTOR).methodName("when"));
    }

    @Test
    void anAcronymWhoseFirstLetterTheParentLoweredIsOneWordInEverySnakeCaseLanguage() {
        for (ModelDescriptor descriptor : new ModelDescriptor[] {
            RubyModelDescriptor.DESCRIPTOR, PythonModelDescriptor.DESCRIPTOR,
            RustModelDescriptor.DESCRIPTOR, ElixirModelDescriptor.DESCRIPTOR}) {
            CodeNames names = names(descriptor);
            assertAll(
                    () -> assertEquals("statusr153", names.methodName("sTATUSR153")),
                    () -> assertEquals("api_key", names.methodName("aPIKey")),
                    () -> assertEquals("statusr153", names.methodName("STATUSr153")));
        }
    }

    @Test
    void anOperationNameThatIsNotALoweredAcronymKeepsItsWordBoundaries() {
        CodeNames python = names(PythonModelDescriptor.DESCRIPTOR);
        assertAll(
                () -> assertEquals("get_user", python.methodName("getUser")),
                () -> assertEquals("x_axis", python.methodName("xAxis")),
                () -> assertEquals("status_0", python.methodName("status_0")),
                () -> assertEquals("STATUSR153", names(GoModelDescriptor.DESCRIPTOR).methodName("sTATUSR153")),
                () -> assertEquals("statusr153", names(KotlinModelDescriptor.DESCRIPTOR).methodName("sTATUSR153")));
    }

    @Test
    void aParameterNamedLikeAnInjectedArgumentTakesTheSuffix() {
        CodeNames ruby = names(RubyModelDescriptor.DESCRIPTOR);
        assertEquals("options_param", ruby.parameterName("options", ruby::variableName));
    }

    @Test
    void aParameterNamedLikeTheRetryDecisionTakesTheSuffixInEveryLanguage() {
        for (final ModelDescriptor language : java.util.List.of(
                CSharpModelDescriptor.DESCRIPTOR, io.github.mridang.codegen.generators.dart.DartModelDescriptor.DESCRIPTOR,
                ElixirModelDescriptor.DESCRIPTOR, GoModelDescriptor.DESCRIPTOR,
                io.github.mridang.codegen.generators.java.JavaModelDescriptor.DESCRIPTOR, KotlinModelDescriptor.DESCRIPTOR,
                NodeModelDescriptor.DESCRIPTOR, io.github.mridang.codegen.generators.php.PhpModelDescriptor.DESCRIPTOR,
                PythonModelDescriptor.DESCRIPTOR, RubyModelDescriptor.DESCRIPTOR,
                RustModelDescriptor.DESCRIPTOR, io.github.mridang.codegen.generators.swift.SwiftModelDescriptor.DESCRIPTOR)) {
            final CodeNames names = names(language);
            final String name = names.parameterName("shouldRetry", names::variableName);
            assertTrue(name.endsWith(language.injectedArgumentSuffix()) && !language.injectedArgumentSuffix().isEmpty(), name);
        }
    }

    @Test
    void anElixirArgumentTakesItsReservedWordEscapeAsASuffix() {
        CodeNames elixir = names(ElixirModelDescriptor.DESCRIPTOR);
        assertAll(
                () -> assertEquals("quote_", elixir.argumentName("_quote")),
                () -> assertEquals("id_", elixir.argumentName("_id")),
                () -> assertEquals("name", elixir.argumentName("name")),
                () -> assertEquals("_quote", elixir.variableName("quote")),
                () -> assertEquals("_quote", names(RubyModelDescriptor.DESCRIPTOR).argumentName("_quote")));
    }

    @Test
    void aGoVariableIsNeverEscaped() {
        assertEquals("Type", names(GoModelDescriptor.DESCRIPTOR).variableName("type"));
    }

    @Test
    void anOperationWithARawMarkerNamesItsTypesWithoutIt() {
        assertEquals("else", CodeNames.operationTypeStem("r#else"));
    }

    @Test
    void anApiClassIsNamedAfterItsTag() {
        assertAll(
                () -> assertEquals("PetStoreApi", CodeNames.apiName("pet_store")),
                () -> assertEquals("DefaultApi", CodeNames.apiName("")));
    }

    @Test
    void aFileIsNamedInTheFileCasingOfItsLanguage() {
        assertAll(
                () -> assertEquals("status2xx", names(RubyModelDescriptor.DESCRIPTOR).fileName("Status2xx")),
                () -> assertEquals("Status_2xx", names(KotlinModelDescriptor.DESCRIPTOR).fileName("Status_2xx")));
    }

    @Test
    void aFileNameDoesNotReadTheRunInput() {
        CodeNames names = new CodeNames(RubyModelDescriptor.DESCRIPTOR, s -> s, () -> {
            throw new AssertionError("asked before the document is read");
        });
        assertEquals("pet_store", names.fileName("PetStore"));
    }

    @Test
    void aFileNameTheGoToolWouldLeaveOutOfTheBuildTakesATrailingUnderscore() {
        CodeNames go = names(GoModelDescriptor.DESCRIPTOR);
        assertAll(
                () -> assertEquals("load_test_", go.fileName("LoadTest")),
                () -> assertEquals("foo_linux_", go.fileName("FooLinux")),
                () -> assertEquals("foo_windows_", go.fileName("FooWindows")),
                () -> assertEquals("foo_js_", go.fileName("FooJs")),
                () -> assertEquals("foo_wasm_", go.fileName("FooWasm")),
                () -> assertEquals("foo_linux_test_", go.fileName("FooLinuxTest")));
    }

    @Test
    void aFileNameTheGoToolBuildsIsUnchanged() {
        CodeNames go = names(GoModelDescriptor.DESCRIPTOR);
        assertAll(
                () -> assertEquals("test", go.fileName("Test")),
                () -> assertEquals("linux", go.fileName("Linux")),
                () -> assertEquals("latest", go.fileName("Latest")),
                () -> assertEquals("test_result", go.fileName("TestResult")),
                () -> assertEquals("contest_entry", go.fileName("ContestEntry")),
                () -> assertEquals("foo_unix", go.fileName("FooUnix")));
    }

    @Test
    void aFileNameTheGeneratorWritesItselfTakesATrailingUnderscore() {
        assertAll(
                () -> assertEquals("mod_", names(RustModelDescriptor.DESCRIPTOR).fileName("Mod")),
                () -> assertEquals("base64_serde_", names(RustModelDescriptor.DESCRIPTOR).fileName("Base64Serde")),
                () -> assertEquals("index_", names(NodeModelDescriptor.DESCRIPTOR).fileName("Index")),
                () -> assertEquals("models_module_", names(ElixirModelDescriptor.DESCRIPTOR).fileName("ModelsModule")),
                () -> assertEquals("json_marshal_", names(GoModelDescriptor.DESCRIPTOR).fileName("JsonMarshal")));
    }

    @Test
    void aFileNameThatOnlyContainsAReservedFileNameIsUnchanged() {
        assertAll(
                () -> assertEquals("mod_info", names(RustModelDescriptor.DESCRIPTOR).fileName("ModInfo")),
                () -> assertEquals("index-entry", names(NodeModelDescriptor.DESCRIPTOR).fileName("IndexEntry")),
                () -> assertEquals("search-index", names(NodeModelDescriptor.DESCRIPTOR).fileName("SearchIndex")),
                () -> assertEquals("models", names(ElixirModelDescriptor.DESCRIPTOR).fileName("Models")),
                () -> assertEquals("json", names(GoModelDescriptor.DESCRIPTOR).fileName("Json")),
                () -> assertEquals("index", names(RubyModelDescriptor.DESCRIPTOR).fileName("Index")),
                () -> assertEquals("mod", names(PythonModelDescriptor.DESCRIPTOR).fileName("Mod")));
    }

    @Test
    void aFileNameIsNotEscapedInALanguageThatReservesNoSuffix() {
        assertEquals("load_test", names(RubyModelDescriptor.DESCRIPTOR).fileName("LoadTest"));
    }

    @Test
    void aModelFolderTakesItsLayoutOnlyWhenEveryPlaceholderIsFilled() {
        assertAll(
                () -> assertEquals("lib/Models", CodeNames.modelFolder("lib/Models", "src", "a.b")),
                () -> assertEquals("src/a/b", CodeNames.modelFolder("lib/{package}", "src", "a.b")),
                () -> assertEquals("src/a/b", CodeNames.modelFolder("", "src", "a.b")));
    }

    @Test
    void aSubPathIsThePackageBelowTheRootPackage() {
        assertAll(
                () -> assertEquals("Models", CodeNames.subPath("Acme\\Client\\Models", "Acme\\Client")),
                () -> assertEquals("a/b", CodeNames.subPath("a.b", "")));
    }

    @Test
    void anEnumMemberOutsideTheModelsIsEscapedWhenItIsReservedInAnyCase() {
        assertAll(
                () -> assertEquals("_Max", names(GoModelDescriptor.DESCRIPTOR).enumMemberName("max", false)),
                () -> assertEquals("Red", names(GoModelDescriptor.DESCRIPTOR).enumMemberName("red", false)));
    }

    @Test
    void aTypeWithASpaceIsNotImportedAsAClass() {
        assertEquals("List of Pet", names(GoModelDescriptor.DESCRIPTOR).modelImport("List of Pet", "pkg", () -> "x"));
    }

    @Test
    void aModelImportFillsThePatternOfTheLanguage() {
        String pattern = RubyModelDescriptor.DESCRIPTOR.modelImport();
        assertEquals(
                pattern.replace("{package}", "pkg").replace("{file}", "pet_store").replace("{Name}", "PetStore"),
                names(RubyModelDescriptor.DESCRIPTOR).modelImport("PetStore", "pkg", () -> "pet_store"));
    }

    @Test
    void theFlowOfASecuritySchemeGivesTheSuffixOfItsAuthenticator() {
        assertAll(
                () -> assertEquals("", CodeNames.flowSuffix(true, true, true, "implicit")),
                () -> assertEquals("AuthorizationCode", CodeNames.flowSuffix(false, true, false, "accessCode")),
                () -> assertEquals("Password", CodeNames.flowSuffix(false, false, true, "password")),
                () -> assertEquals("ClientCredentials", CodeNames.flowSuffix(false, false, false, "application")),
                () -> assertEquals("Implicit", CodeNames.flowSuffix(false, false, false, "implicit")),
                () -> assertEquals("", CodeNames.flowSuffix(false, false, false, null)));
    }

    @Test
    void theErrorPrefixIsCapitalisedAndABlankOneIsTheFallback() {
        assertAll(
                () -> assertEquals("Acme", CodeNames.errorPrefix("  acme ", "OpenAPI")),
                () -> assertEquals("APIx", CodeNames.errorPrefix("aPIx", "OpenAPI")),
                () -> assertEquals("OpenAPI", CodeNames.errorPrefix("   ", "OpenAPI")));
    }

    @Test
    void aPagesMethodTakesTheSuffixOfTheMethodNameStyle() {
        assertAll(
                () -> assertEquals("listItemsPages", CodeNames.pagesMethodName("listItems")),
                () -> assertEquals("list_items_pages", CodeNames.pagesMethodName("list_items")),
                () -> assertEquals("delete__pages", CodeNames.pagesMethodName("delete_")),
                () -> assertEquals("", CodeNames.pagesMethodName(null)),
                () -> assertEquals("", CodeNames.pagesMethodName("")));
    }

    @Test
    void aPageFetchMethodFillsThePatternOfItsLanguage() {
        assertAll(
                () -> assertEquals("fetchListItemsPage", CodeNames.pageFetchName("ListItems", "fetch%sPage")),
                () -> assertEquals("_list_items_page", CodeNames.pageFetchName("list_items", "_%s_page")),
                () -> assertEquals("", CodeNames.pageFetchName(null, "%sPage")),
                () -> assertEquals("", CodeNames.pageFetchName("", "%sPage")));
    }

    @Test
    void anHttpInfoMethodTakesTheSuffixOfItsLanguage() {
        assertAll(
                () -> assertEquals("getPetWithHttpInfo", CodeNames.httpInfoName("getPet", "WithHttpInfo")),
                () -> assertEquals("get_pet_with_http_info", CodeNames.httpInfoName("get_pet", "_with_http_info")),
                () -> assertEquals("enum__with_http_info", CodeNames.httpInfoName("enum_", "_with_http_info")),
                () -> assertEquals("getPetWithHttpInfoAsync", CodeNames.httpInfoName("getPet", "WithHttpInfoAsync")),
                () -> assertEquals("", CodeNames.httpInfoName(null, "WithHttpInfo")),
                () -> assertEquals("", CodeNames.httpInfoName("", "WithHttpInfo")));
    }

    @Test
    void aCompanionMethodIsWrittenLikeTheHttpInfoSuffixOfItsLanguage() {
        assertAll(
                () -> assertEquals("getPetAsRequest", CodeNames.companionName("getPet", "WithHttpInfo", "AsRequest")),
                () -> assertEquals("get_pet_with_streaming_response",
                        CodeNames.companionName("get_pet", "_with_http_info", "WithStreamingResponse")),
                () -> assertEquals("GetPetAsRequestAsync",
                        CodeNames.companionName("GetPet", "WithHttpInfoAsync", "AsRequest")),
                () -> assertEquals("", CodeNames.companionName(null, "WithHttpInfo", "AsRequest")),
                () -> assertEquals("", CodeNames.companionName("", "WithHttpInfo", "AsRequest")));
    }

    @Test
    void aStreamMethodDropsTheEscapeOfAReservedWord() {
        assertAll(
                () -> assertEquals("replaceBlobStream", CodeNames.streamMethodName("replaceBlob")),
                () -> assertEquals("replace_blob_stream", CodeNames.streamMethodName("replace_blob")),
                () -> assertEquals("deleteStream", CodeNames.streamMethodName("delete_")),
                () -> assertEquals("", CodeNames.streamMethodName(null)),
                () -> assertEquals("", CodeNames.streamMethodName("")));
    }

    @Test
    void serverEnumConstantNamesAreLegalUpperSnakeIdentifiers() {
        assertAll(
                () -> assertEquals("US", CodeNames.serverEnumConstantName("us")),
                () -> assertEquals("A_B", CodeNames.serverEnumConstantName("a&b")),
                () -> assertEquals("IT_S", CodeNames.serverEnumConstantName("it's")),
                () -> assertEquals("EU_WEST_1", CodeNames.serverEnumConstantName("eu-west.1")),
                () -> assertEquals("N2ND", CodeNames.serverEnumConstantName("2nd")),
                () -> assertEquals("VALUE_0026", CodeNames.serverEnumConstantName("&")),
                () -> assertEquals("EMPTY", CodeNames.serverEnumConstantName("")));
    }

    @Test
    void aServerVariantNameFallsBackToServerAndItsIndexWhenUnusable() {
        assertAll(
                () -> assertEquals("Mirror", CodeNames.serverVariantName("Mirror", 2, Set.of(), Set.of())),
                () -> assertEquals("Server0", CodeNames.serverVariantName(null, 0, Set.of(), Set.of())),
                () -> assertEquals("Server1", CodeNames.serverVariantName("1st region", 1, Set.of(), Set.of())),
                () -> assertEquals("Server1", CodeNames.serverVariantName("\u00e9", 1, Set.of(), Set.of())),
                () -> assertEquals("Server2", CodeNames.serverVariantName("Mirror", 2, Set.of("Mirror"), Set.of())),
                () -> assertEquals("Server1", CodeNames.serverVariantName("Region", 1, Set.of(), Set.of("Region"))),
                () -> assertEquals("Server11", CodeNames.serverVariantName(null, 1, Set.of("Server1"), Set.of())));
    }

    @Test
    void theStatusClassIsRenamedOnlyWhereTheLanguageSaysSo() {
        assertAll(
                () -> assertEquals("NotImplementedStatusException",
                        names(CSharpModelDescriptor.DESCRIPTOR).statusClassName("NotImplemented", "Exception")),
                () -> assertEquals("NotFoundException",
                        names(CSharpModelDescriptor.DESCRIPTOR).statusClassName("NotFound", "Exception")),
                () -> assertEquals("NotImplementedException",
                        names(KotlinModelDescriptor.DESCRIPTOR).statusClassName("NotImplemented", "Exception")));
    }

    @Test
    void anOperationTypeStemDropsTheRawIdentifierMarker() {
        assertAll(
                () -> assertEquals("else", CodeNames.operationTypeStem("r#else")),
                () -> assertEquals("getPet", CodeNames.operationTypeStem("getPet")));
    }

    private static String clientProperty(ModelDescriptor descriptor, String apiClass) {
        return names(descriptor).clientPropertyName(apiClass, UnaryOperator.identity(),
                "Default"::equals, word -> "_" + word);
    }

    @Test
    void aClientPropertyIsTheApiClassWithoutItsSuffixInTheVariableCasing() {
        assertAll(
                () -> assertEquals("Pet", clientProperty(KotlinModelDescriptor.DESCRIPTOR, "PetApi")),
                () -> assertEquals("api", clientProperty(KotlinModelDescriptor.DESCRIPTOR, "Api")),
                () -> assertEquals("_Default", clientProperty(KotlinModelDescriptor.DESCRIPTOR, "DefaultApi")));
    }

    @Test
    void aClientPropertyNamedByAVisualBasicKeywordTakesTheApiSuffixInCSharp() {
        assertAll(
                () -> assertEquals("MeApi", clientProperty(CSharpModelDescriptor.DESCRIPTOR, "MeApi")),
                () -> assertEquals("ErrorApi", clientProperty(CSharpModelDescriptor.DESCRIPTOR, "ErrorApi")),
                () -> assertEquals("Pet", clientProperty(CSharpModelDescriptor.DESCRIPTOR, "PetApi")),
                () -> assertEquals("_Default", clientProperty(CSharpModelDescriptor.DESCRIPTOR, "DefaultApi")),
                () -> assertEquals("Me", clientProperty(KotlinModelDescriptor.DESCRIPTOR, "MeApi")));
    }

    @Test
    void theAccessorSuffixIsTheUnescapedGroupNameCapitalised() {
        assertAll(
                () -> assertEquals("Default", names(KotlinModelDescriptor.DESCRIPTOR)
                        .clientAccessorSuffix("DefaultApi", UnaryOperator.identity())),
                () -> assertEquals("PetStore", names(NodeModelDescriptor.DESCRIPTOR)
                        .clientAccessorSuffix("PetStoreApi", UnaryOperator.identity())),
                () -> assertEquals("Me", names(CSharpModelDescriptor.DESCRIPTOR)
                        .clientAccessorSuffix("MeApi", UnaryOperator.identity())));
    }

    @Test
    void aClientPropertyTakesTheCasingTheLanguageDeclares() {
        assertEquals("petStore", clientProperty(NodeModelDescriptor.DESCRIPTOR, "PetStoreApi"));
    }
}
