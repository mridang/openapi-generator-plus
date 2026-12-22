package io.github.mridang.codegen.generators;

import java.util.ArrayList;
import java.util.List;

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
            "png PNG image/png",
            "jpg JPG image/jpeg",
            "jpeg JPEG image/jpeg",
            "gif GIF image/gif",
            "webp WEBP image/webp",
            "avif AVIF image/avif",
            "heic HEIC image/heic",
            "bmp BMP image/bmp",
            "svg SVG image/svg+xml",
            "tif TIF image/tiff",
            "tiff TIFF image/tiff",
            "ico ICO image/x-icon",
            "pdf PDF application/pdf",
            "json JSON application/json",
            "xml XML application/xml",
            "yaml YAML application/yaml",
            "yml YML application/yaml",
            "zip ZIP application/zip",
            "gz GZ application/gzip",
            "gzip GZIP application/gzip",
            "tar TAR application/x-tar",
            "7z 7Z application/x-7z-compressed",
            "rtf RTF application/rtf",
            "txt TXT text/plain",
            "md MD text/markdown",
            "csv CSV text/csv",
            "html HTML text/html",
            "htm HTM text/html",
            "css CSS text/css",
            "js JS text/javascript",
            "mp3 MP3 audio/mpeg",
            "m4a M4A audio/mp4",
            "aac AAC audio/aac",
            "flac FLAC audio/flac",
            "wav WAV audio/wav",
            "ogg OGG audio/ogg",
            "mp4 MP4 video/mp4",
            "webm WEBM video/webm",
            "mov MOV video/quicktime",
            "avi AVI video/x-msvideo",
            "doc DOC application/msword",
            "docx DOCX application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "xls XLS application/vnd.ms-excel",
            "xlsx XLSX application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "ppt PPT application/vnd.ms-powerpoint",
            "pptx PPTX application/vnd.openxmlformats-officedocument.presentationml.presentation");

    private FileMediaTypes() {}

    /** The rows in the order the templates print them. */
    static List<Row> rows() {
        return ROWS;
    }

    private static List<Row> rows(String... lines) {
        final List<Row> rows = new ArrayList<>();
        for (final String line : lines) {
            final int first = line.indexOf(' ');
            final int second = line.indexOf(' ', first + 1);
            rows.add(new Row(line.substring(0, first), line.substring(first + 1, second), line.substring(second + 1)));
        }
        return List.copyOf(rows);
    }
}
