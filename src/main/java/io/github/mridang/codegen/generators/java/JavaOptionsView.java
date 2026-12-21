package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.List;
import java.util.Map;

/** The lists the logicless Java template of an Options class loops over, added to its rows. */
final class JavaOptionsView {

    private JavaOptionsView() {}

    /**
     * Adds the lists to the data of one Options class.
     *
     * @param context the data of the class
     * @param rows the fields of the class, in order
     * @param docText how prose is written into a comment
     */
    static void attach(Map<String, Object> context, List<Map<String, Object>> rows, DocText docText) {
        context.put("javaCopies", OptionalBlock.when(OptionalBlock.isSet(context.get("hasCopy"))));
        boolean first = true;
        for (final Map<String, Object> row : rows) {
            decide(row, docText);
            if (OptionalBlock.isSet(row.get("required"))) {
                row.put("lead", first ? "" : ", ");
                first = false;
            }
        }
    }


    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    static void decide(Map<String, Object> row, DocText docText) {
        final boolean required = OptionalBlock.isSet(row.get("required"));
        final boolean nullable = OptionalBlock.isSet(row.get("requiredNullable"));
        final boolean collection = OptionalBlock.isSet(row.get("isMutableCollection"));
        final boolean bytes = OptionalBlock.isSet(row.get("isByteArrayParam"));
        final Object description = row.get("description");
        row.put("deprecatedMarks", when(OptionalBlock.isSet(row.get("deprecated"))));
        row.put("nullableMarks", when(nullable));
        row.put("nullMark", nullable ? "@Nullable " : "");
        row.put("nullDoc", nullable ? ", or {@code null}" : "");
        row.put("requiredFields", when(required));
        row.put("optionalFields", when(!required));
        row.put("fixedFields", when(required && !nullable));
        row.put("nullableFields", when(required && nullable));
        row.put("descriptionDocs", description == null || "".equals(description)
                ? List.of()
                : List.of(docText.comment(DocText.Unescape.DOUBLE_QUOTED.apply(description.toString()))));
        row.put("paramDoc", description == null || "".equals(description)
                ? "the {@code " + com.samskivert.mustache.Escapers.HTML.escape(String.valueOf(row.get("paramName")))
                        + "} parameter"
                : docText.comment(DocText.Unescape.DOUBLE_QUOTED.apply(description.toString())));
        row.put("collectionValues", when(collection));
        row.put("uncopiedValues", when(!collection));
        row.put("byteValues", when(!collection && bytes));
        row.put("directValues", when(!collection && !bytes));
        row.put("nullSafeClones", when(bytes && (!required || nullable)));
        row.put("plainClones", when(bytes && required && !nullable));
        row.put("plainReturns", when(!bytes));
        row.put("collectionCopies", when(!required && collection));
        row.put("byteCopies", when(!required && !collection && bytes));
        row.put("directCopies", when(!required && !collection && !bytes));
    }
}
