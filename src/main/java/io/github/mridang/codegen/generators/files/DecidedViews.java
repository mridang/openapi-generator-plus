package io.github.mridang.codegen.generators.files;

import java.util.Map;
import javax.annotation.Nullable;

/**
 * The decided views of the entries the shared generator hands to templates as maps: servers and their
 * variables, security scheme wrappers and the group of operations of one API class. An entry carries its
 * view under a key of its own ({@code decidedServer}, {@code decidedVariable}, ...), so that a loop over
 * the entries does not hide the client view {@code decided}. Every accessor has a prefix, because the
 * thin-templates check allows a section by accessor name.
 *
 * <p>A view reads its entry when the template asks, so what a language rewrites after the shared
 * decisions were made is what the template sees.
 */
public final class DecidedViews {

    private DecidedViews() {}

    /**
     * Attaches the view of a server, or of a server variant of an operation, to its entry.
     *
     * @param entry the entry
     */
    public static void server(Map<String, Object> entry) {
        entry.put("decidedServer", new Server(entry));
    }

    /**
     * Attaches the view of a server variable to its entry.
     *
     * @param entry the entry
     */
    public static void variable(Map<String, Object> entry) {
        entry.put("decidedVariable", new Variable(entry));
    }

    /**
     * Attaches the view of the operations of one API class to their data.
     *
     * @param operations the data of the API class
     */
    public static void operations(Map<String, Object> operations) {
        operations.put("decidedOperations", new Operations(operations));
    }

    /** A server of the document or a server variant of an operation. */
    public static final class Server {
        private final Map<String, Object> entry;

        Server(Map<String, Object> entry) {
            this.entry = entry;
        }

        /** The description of the server, absent when it has none. */
        @Nullable
        public Object serverText() {
            return entry.get("serverDescription");
        }

        /** The name the document gives the server, absent when it has none. */
        @Nullable
        public Object serverGivenName() {
            return entry.get("serverName");
        }

        /** Whether the URL of the server has variables. */
        @Nullable
        public Object serverTemplated() {
            return entry.get("hasVariables");
        }
    }

    /** A variable of a server URL. */
    public static final class Variable {
        private final Map<String, Object> entry;

        Variable(Map<String, Object> entry) {
            this.entry = entry;
        }

        /** The description of the variable, absent when it has none. */
        @Nullable
        public Object variableText() {
            return entry.get("varDescription");
        }

        /** Whether the document restricts the variable to a list of values. */
        @Nullable
        public Object variableRestricted() {
            return entry.get("hasEnumValues");
        }

        /** The values the variable is restricted to, as the document writes them. */
        @Nullable
        public Object variableChoices() {
            return entry.get("varEnumValues");
        }

        /** The members of the type that holds the values of the variable. */
        @Nullable
        public Object variableMembers() {
            return entry.get("enumValues");
        }
    }

    /** The operations of one API class. */
    public static final class Operations {
        private final Map<String, Object> data;

        Operations(Map<String, Object> data) {
            this.data = data;
        }

        /** The server selector types of the operations that declare servers of their own. */
        @Nullable
        public Object operationsServerTypes() {
            return data.get("serverTypeDefs");
        }
    }
}
