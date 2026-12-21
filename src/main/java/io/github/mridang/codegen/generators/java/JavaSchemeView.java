package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/** The lists the logicless templates of a scheme authenticator and of a schema error loop over. */
final class JavaSchemeView {

    private JavaSchemeView() {}

    private static boolean flag(Map<String, Object> context, String key) {
        return Boolean.TRUE.equals(context.get(key));
    }

    private static List<?> rows(Map<String, Object> context, String key) {
        final Object found = context.get(key);
        return found instanceof List ? (List<?>) found : List.of();
    }

    /**
     * Adds the lists to the data of one scheme authenticator.
     *
     * @param context the data of the authenticator
     */
    static void attachScheme(Map<String, Object> context) {
        context.put("oauthClass", OptionalBlock.when(flag(context, "isOAuth")));
        context.put("wrapperClass", OptionalBlock.when(!flag(context, "isOAuth")));
        context.put("deprecationNotes", OptionalBlock.when(flag(context, "schemeDeprecated")));
        context.put("metadataConstants", OptionalBlock.when(flag(context, "hasOAuth2MetadataUrl")));
        context.put("bearerParts", OptionalBlock.when(flag(context, "isBearerWrapper")));
        context.put("digestParts", OptionalBlock.when(flag(context, "isDigestWrapper")));
        context.put("implementsChallenge", flag(context, "isDigestWrapper") ? " implements ChallengeAuthenticator" : "");
        context.put("environmentReaders", OptionalBlock.when(flag(context, "hasEnvVars")));
        final List<Map<String, Object>> arguments = new ArrayList<>();
        for (final Object item : rows(context, "constructorParams")) {
            final Map<?, ?> param = (Map<?, ?>) item;
            final Map<String, Object> row = new HashMap<>();
            row.put("name", param.get("name"));
            row.put("type", param.get("type"));
            row.put("lead", arguments.isEmpty() ? "" : ", ");
            row.put("laterNull", arguments.isEmpty() ? "" : ", null");
            final boolean env = Boolean.TRUE.equals(param.get("hasEnv"));
            row.put("credentialDoc", credentialDoc(param.get("name"), env ? param.get("envName") : null));
            row.put("nullMark", env ? "@Nullable " : "");
            arguments.add(row);
        }
        context.put("credentials", arguments);
        final List<Map<String, Object>> superArguments = new ArrayList<>();
        for (final Object value : rows(context, "superArgs")) {
            superArguments.add(Map.of("value", value, "lead", superArguments.isEmpty() ? "" : ", "));
        }
        context.put("baseArguments", superArguments);
    }

    /**
     * The text of the {@code @param} line of one credential, with its spec text escaped as the template did.
     *
     * @param name the name of the credential
     * @param environmentName the environment variable that fills it when it is null, or null for none
     * @return the description of the credential
     */
    static String credentialDoc(@Nullable Object name, @Nullable Object environmentName) {
        final String base = "the " + escaped(name) + " credential";
        return environmentName == null ? base : base + "; when {@code null} it is read from the {@code "
                + escaped(environmentName) + "} environment variable";
    }

    private static String escaped(@Nullable Object value) {
        return com.samskivert.mustache.Escapers.HTML.escape(String.valueOf(value));
    }

    /**
     * Adds the lists to the data of one schema error type.
     *
     * @param context the data of the error type
     */
    static void attachError(Map<String, Object> context) {
        context.put("familyParts", OptionalBlock.when(flag(context, "parentIsFamily")));
        context.put("familyStatus", flag(context, "parentIsFamily") ? "statusCode, " : "");
        final List<Map<String, Object>> statuses = new ArrayList<>();
        for (final Object status : rows(context, "statuses")) {
            statuses.add(Map.of("status", status, "lead", statuses.isEmpty() ? "" : ", "));
        }
        context.put("declaredStatuses", statuses);
    }
}
