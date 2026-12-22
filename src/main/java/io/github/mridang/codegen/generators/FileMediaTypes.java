package io.github.mridang.codegen.generators;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The one table that maps a file extension to the media type of a multipart file part (D321). Every SDK writes the
 * same rows into its own source, so a file name gets the same {@code Content-Type} in every language and on every host.
 */
final class FileMediaTypes {

    /** The media type of a file with no extension, or with one the table does not list. */
    static final String UNKNOWN = "application/octet-stream";

    /**
     * One row as a template prints it.
     *
     * @param extension the extension in lower case, without the dot
     * @param upperExtension the extension in upper case, for a language that folds text to upper case
     * @param mediaType the media type
     */
    public record Row(String extension, String upperExtension, String mediaType) {}

    private static final List<Row> ROWS = rows(
            "png image/png",
            "jpg image/jpeg",
            "jpeg image/jpeg",
            "gif image/gif",
            "webp image/webp",
            "avif image/avif",
            "heic image/heic",
            "bmp image/bmp",
            "svg image/svg+xml",
            "tif image/tiff",
            "tiff image/tiff",
            "ico image/x-icon",
            "pdf application/pdf",
            "json application/json",
            "xml application/xml",
            "yaml application/yaml",
            "yml application/yaml",
            "zip application/zip",
            "gz application/gzip",
            "gzip application/gzip",
            "tar application/x-tar",
            "7z application/x-7z-compressed",
            "rtf application/rtf",
            "txt text/plain",
            "md text/markdown",
            "csv text/csv",
            "html text/html",
            "htm text/html",
            "css text/css",
            "js text/javascript",
            "mp3 audio/mpeg",
            "m4a audio/mp4",
            "aac audio/aac",
            "flac audio/flac",
            "wav audio/wav",
            "ogg audio/ogg",
            "mp4 video/mp4",
            "webm video/webm",
            "mov video/quicktime",
            "avi video/x-msvideo",
            "doc application/msword",
            "docx application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "xls application/vnd.ms-excel",
            "xlsx application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "ppt application/vnd.ms-powerpoint",
            "pptx application/vnd.openxmlformats-officedocument.presentationml.presentation");

    private FileMediaTypes() {}

    /** The rows in the order the templates print them. */
    static List<Row> rows() {
        return ROWS;
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "The extensions of the table are ASCII")
    private static List<Row> rows(String... pairs) {
        final List<Row> rows = new ArrayList<>();
        for (final String pair : pairs) {
            final int space = pair.indexOf(' ');
            final String extension = pair.substring(0, space);
            rows.add(new Row(extension, extension.toUpperCase(Locale.ROOT), pair.substring(space + 1)));
        }
        return List.copyOf(rows);
    }
}
