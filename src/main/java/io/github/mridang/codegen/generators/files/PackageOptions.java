package io.github.mridang.codegen.generators.files;

import com.google.common.base.Splitter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;

/**
 * The options that describe the published package. They are registered once and read once, so every SDK takes
 * the same options and treats their values alike (D413, D1064). A language only decides where its manifest and
 * its README print them.
 */
public final class PackageOptions {

    /** The option that names the source repository. */
    public static final String REPOSITORY_URL = "repositoryUrl";

    /** The option that names the home page of the project. */
    public static final String HOMEPAGE_URL = "homepageUrl";

    /** The option that names the authors, separated by commas. */
    public static final String AUTHORS = "authors";

    /** The option that names the documentation. */
    public static final String DOCUMENTATION_URL = "documentationUrl";

    /** The option that names the issue tracker. */
    public static final String ISSUE_TRACKER_URL = "issueTrackerUrl";

    /** The option that holds the SPDX identifier of the license. */
    public static final String LICENSE_ID = "licenseId";

    /** The option that holds the address of the license text. */
    public static final String LICENSE_URL = "licenseUrl";

    /** The key under which {@link #read} keeps the names of the authors one by one. */
    private static final String AUTHOR_NAMES = "authorNames";

    /** The URL options, in the order a manifest lists them. */
    public static final List<String> URLS =
            List.of(REPOSITORY_URL, HOMEPAGE_URL, DOCUMENTATION_URL, ISSUE_TRACKER_URL);

    private PackageOptions() {
    }

    /**
     * Declares the options of the package and those of the generation run.
     *
     * @param options the options of the generator, added to in place
     */
    public static void register(List<CliOption> options) {
        options.add(CliOption.newString(REPOSITORY_URL,
                "Source repository URL, written to the package manifest and the README (default: none)."));
        options.add(CliOption.newString(HOMEPAGE_URL,
                "Project home page URL, written to the package manifest and the README (default: repositoryUrl)."));
        options.add(CliOption.newString(AUTHORS,
                "Comma-separated author names, written to the package manifest and the README (default: the "
                        + "contact of the document where the manifest has an author)."));
        options.add(CliOption.newString(DOCUMENTATION_URL,
                "Documentation URL, written to the package manifest and the README (default: none)."));
        options.add(CliOption.newString(ISSUE_TRACKER_URL,
                "Issue tracker URL, written to the package manifest and the README (default: none)."));
        options.add(CliOption.newString(LICENSE_ID,
                "SPDX identifier of the package license, also read under the name license (default: the license of the document, else MIT)."));
        options.add(CliOption.newString(LICENSE_URL,
                "URL of the license text (default: the one of the document, else derived from licenseId)."));
        options.add(CliOption.newBoolean("skipFormatter",
                "Whether to leave the generated files as the templates write them and start no formatter "
                        + "container (default: false).")
                .defaultValue("false"));
        options.add(CliOption.newString(GenerationThreads.OPTION,
                "Number of threads for the work that is independent per file (default: the number of processors)."));
    }

    /**
     * Brings the values the caller gave into one form: a blank value counts as absent, a URL has no white space
     * around it, the home page falls back to the repository, and the authors are names separated by a comma and
     * a space. {@code license}, the name the package manifests use, is read as {@code licenseId} when that is absent.
     *
     * @param values the option values, changed in place
     */
    public static void read(Map<String, Object> values) {
        if (Objects.toString(values.get(LICENSE_ID), "").isBlank() && values.get("license") != null) {
            values.put(LICENSE_ID, values.get("license"));
        }
        for (final String option : List.of(REPOSITORY_URL, HOMEPAGE_URL, DOCUMENTATION_URL, ISSUE_TRACKER_URL,
                LICENSE_ID, LICENSE_URL)) {
            putOrRemove(values, option, Objects.toString(values.get(option), ""));
        }
        final Object repository = values.get(REPOSITORY_URL);
        if (repository != null && !values.containsKey(HOMEPAGE_URL)) {
            values.put(HOMEPAGE_URL, repository);
        }
        final List<String> names = authors(values.get(AUTHORS));
        if (names.isEmpty()) {
            values.remove(AUTHOR_NAMES);
        } else {
            values.put(AUTHOR_NAMES, names);
        }
        putOrRemove(values, AUTHORS, String.join(", ", names));
    }

    /**
     * The names of the authors, each as the caller gave it: a name in a list may contain a comma.
     *
     * @param values the option values, after {@link #read}
     * @return the names
     */
    public static List<String> authorNames(Map<String, Object> values) {
        return values.get(AUTHOR_NAMES) instanceof List<?> names
                ? names.stream().map(String::valueOf).toList() : authors(values.get(AUTHORS));
    }

    /**
     * The names in the value of the authors option.
     *
     * @param value names separated by commas, or a list of names, or null
     * @return the names, trimmed and without the blank ones
     */
    public static List<String> authors(@Nullable Object value) {
        final List<String> names = new ArrayList<>();
        if (value instanceof Iterable<?>) {
            for (final Object name : (Iterable<?>) value) {
                names.add(String.valueOf(name).trim());
            }
        } else if (value != null) {
            names.addAll(Splitter.on(',').trimResults().splitToList(value.toString()));
        }
        names.removeIf(String::isEmpty);
        return names;
    }

    private static void putOrRemove(Map<String, Object> values, String option, String value) {
        if (value.isBlank()) {
            values.remove(option);
        } else {
            values.put(option, value.trim());
        }
    }
}
