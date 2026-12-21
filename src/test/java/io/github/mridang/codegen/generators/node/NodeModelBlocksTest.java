package io.github.mridang.codegen.generators.node;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

class NodeModelBlocksTest {

    private static final NodeModelBlocks BLOCKS =
            new NodeModelBlocks(new DocText(NodeModelDescriptor.DESCRIPTOR), v -> v);

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private static Map<?, ?> view(CodegenModel model) {
        BLOCKS.apply(model);
        return (Map<?, ?>) Objects.requireNonNull(model.vendorExtensions.get("nodeView"));
    }

    @Test
    void aSchemaWithNothingToSayHasNoComment() {
        assertEquals(List.of(), BLOCKS.schemaDoc(null, null, false));
    }

    @Test
    void aDescribedDeprecatedSchemaSeparatesTheNote() {
        assertEquals(List.of(Map.of("descriptions", List.of("A thing."), "gapBlocks", YES,
                "deprecatedBlocks", YES, "links", List.of())), BLOCKS.schemaDoc("A thing.", null, true));
        assertEquals(List.of(Map.of("descriptions", List.of(), "gapBlocks", NO,
                "deprecatedBlocks", YES, "links", List.of())), BLOCKS.schemaDoc(null, null, true));
    }

    @Test
    void externalDocumentationIsLinked() {
        assertEquals(List.of(Map.of("descriptions", List.of("A thing."), "gapBlocks", YES, "deprecatedBlocks", NO,
                "links", List.of(Map.of("url", "https://a", "descriptionLine", "More")))),
                BLOCKS.schemaDoc("A thing.", Map.of("url", "https://a", "description", "More"), false));
    }

    private static Map<String, Object> docs(CodegenProperty property, boolean deprecated, boolean readOnly) {
        final Map<String, Object> row = new HashMap<>();
        BLOCKS.propertyDoc(property, deprecated, readOnly, false, row);
        return row;
    }

    @Test
    void anUndescribedDeprecatedPropertyHasOnlyTheNote() {
        final Map<String, Object> row = docs(new CodegenProperty(), true, true);
        assertEquals(YES, row.get("bareDeprecatedBlocks"));
        assertEquals(List.of(), row.get("tagComments"));
        assertEquals(List.of(), row.get("docComments"));
    }

    @Test
    void anUndescribedPropertyHasOneCommentPerTagConstraintsFirst() {
        final CodegenProperty property = new CodegenProperty();
        property.example = "abc";
        property.setMinLength(2);
        assertEquals(List.of(
                Map.of("name", "minLength", "values", List.of("2")),
                Map.of("name", "example", "values", List.of("abc")),
                Map.of("name", "readonly", "values", List.of())),
                docs(property, false, true).get("tagComments"));
    }

    @Test
    void aDescribedPropertyHoldsItsTagsInOneComment() {
        final CodegenProperty property = new CodegenProperty();
        property.description = "The name";
        property.example = "abc";
        property.setMinLength(2);
        assertEquals(List.of(Map.of("descriptionLine", "The name", "deprecatedBlocks", YES, "tags", List.of(
                Map.of("name", "example", "values", List.of("abc")),
                Map.of("name", "minLength", "values", List.of("2"))))),
                docs(property, true, false).get("docComments"));
    }

    @Test
    void importsListTheModelsThenTheLibrariesByRank() {
        final CodegenModel model = new CodegenModel();
        model.vendorExtensions.put("modelImportLines", List.of("import { B } from './b';", "import { A } from './a';"));
        model.vendorExtensions.put("libraryImportLines", List.of("../brand#UUID", "class-transformer#Type",
                "class-transformer#Expose"));
        assertEquals(List.of(Map.of(
                "modelLines", List.of("import { A } from './a';", "import { B } from './b';"),
                "libraries", List.of(
                        Map.of("module", "class-transformer",
                                "names", NodeOperationBlocks.separated(List.of("Expose", "Type"), ", ")),
                        Map.of("module", "../brand", "names", NodeOperationBlocks.separated(List.of("UUID"), ", "))))),
                view(model).get("importBlocks"));
    }

    @Test
    void aModelWithoutADecisionIsAPlainClass() {
        final Map<?, ?> view = view(new CodegenModel());
        assertEquals(YES, view.get("classBlocks"));
        assertEquals(NO, view.get("enumerationBlocks"));
        assertEquals(NO, view.get("tupleBlocks"));
        assertEquals(List.of(), view.get("importBlocks"));
    }

    @Test
    void theRankOfAModuleFollowsItsLocation() {
        assertEquals(0, NodeModelBlocks.importRank("./pet"));
        assertEquals(1, NodeModelBlocks.importRank("decimal.js"));
        assertEquals(2, NodeModelBlocks.importRank("../brand"));
    }

    @Test
    void aPropertyWithoutADecisionDeclaresNothing() {
        final CodegenProperty property = new CodegenProperty();
        BLOCKS.property(property);
        final Map<?, ?> view = (Map<?, ?>) Objects.requireNonNull(property.vendorExtensions.get("nodeView"));
        assertEquals(List.of(), view.get("declarations"));
        assertEquals(NO, view.get("int32Blocks"));
        assertEquals(List.of(), view.get("mapDecoders"));
        assertEquals(List.of(), view.get("enumDeclarations"));
    }

    @Test
    void theMarksAndTheInitialiserOfAFieldFollowItsRequiredness() {
        assertEquals("", NodeModelBlocks.nameMark(false, false));
        assertEquals("?", NodeModelBlocks.nameMark(true, false));
        assertEquals("!", NodeModelBlocks.nameMark(false, true));
        assertEquals("", NodeModelBlocks.initialiserClause(null));
        assertEquals(" = 3", NodeModelBlocks.initialiserClause("3"));
    }

    @Test
    void aDecimalItemMayBeNullOnlyWhenItsArrayIsNullable() {
        assertEquals(", true", NodeModelBlocks.decimalArguments(true));
        assertEquals("", NodeModelBlocks.decimalArguments(false));
    }

    @Test
    void theDecimalEqualityArgumentIsRepeatedForEachDecimalValue() {
        assertEquals("", NodeModelBlocks.decimalEqualityArgument(0));
        assertEquals(", true, true", NodeModelBlocks.decimalEqualityArgument(2));
    }

    @Test
    void theEqualityCommentNamesTheOpenKeysOnlyForAnOpenModel() {
        assertEquals(" (including the\n   * additionalProperties index keys)", NodeModelBlocks.equalityScope(true));
        assertEquals("", NodeModelBlocks.equalityScope(false));
    }

    @Test
    void theExtendsClauseNamesTheParentOnlyWhenThereIsOne() {
        assertEquals(" extends Base", NodeModelBlocks.extendsClause("Base"));
        assertEquals("", NodeModelBlocks.extendsClause(null));
    }
}
