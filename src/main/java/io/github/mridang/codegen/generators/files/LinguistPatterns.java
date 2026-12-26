package io.github.mridang.codegen.generators.files;

import java.nio.file.Path;

/**
 * Builds the path patterns of the {@code .gitattributes} file of an SDK, which marks the code written
 * from the document as generated. A pattern is relative to the root of the SDK and has forward slashes
 * on every platform, as git reads it.
 */
public final class LinguistPatterns {

    private LinguistPatterns() {}

    /**
     * The pattern of every file in a folder, at any depth.
     *
     * @param outputFolder the root of the SDK
     * @param folder the folder, with the root in front of it
     * @return the pattern
     */
    public static String everythingIn(String outputFolder, String folder) {
        return filesIn(outputFolder, folder, "**");
    }

    /**
     * The pattern of the files directly in a folder whose names match a glob.
     *
     * @param outputFolder the root of the SDK
     * @param folder the folder, with the root in front of it
     * @param glob the glob of the file names
     * @return the pattern
     */
    public static String filesIn(String outputFolder, String folder, String glob) {
        final String relative = Path.of(outputFolder).relativize(Path.of(folder)).toString();
        return relative.replace('\\', '/') + "/" + glob;
    }
}
