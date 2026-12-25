package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.operation.DecidedOperation.Argument;
import io.github.mridang.codegen.generators.operation.DecidedOperation.Argument.Role;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ServerPlacementTest {

    @Test
    void placesTheServerSelector() {
        assertPlaced(ServerPlacement.AFTER_REQUIRED_OPTIONS, "PATH OPTIONS BODY SERVER", "PATH OPTIONS BODY SERVER");
        assertPlaced(ServerPlacement.AFTER_REQUIRED_OPTIONS, "PATH OPTIONS SERVER", "PATH OPTIONS SERVER");
        assertPlaced(ServerPlacement.AFTER_REQUIRED_OPTIONS, "PATH SERVER OPTIONS", "PATH SERVER OPTIONS");
        assertPlaced(ServerPlacement.MOVED_BEFORE_OPTIONS, "PATH OPTIONS BODY SERVER", "PATH SERVER OPTIONS BODY");
        assertPlaced(ServerPlacement.MOVED_BEFORE_OPTIONS, "PATH BODY OPTIONS SERVER", "PATH BODY SERVER OPTIONS");
        assertPlaced(ServerPlacement.MOVED_BEFORE_OPTIONS, "PATH OPTIONS SERVER", "PATH SERVER OPTIONS");
        assertPlaced(ServerPlacement.MOVED_BEFORE_OPTIONS, "PATH BODY SERVER OPTIONS", "PATH BODY SERVER OPTIONS");
        assertPlaced(ServerPlacement.MOVED_BEFORE_OPTIONS, "PATH OPTIONS", "PATH OPTIONS");
        assertPlaced(ServerPlacement.MOVED_BEFORE_OPTIONS, "PATH SERVER", "PATH SERVER");
        assertPlaced(ServerPlacement.OPTIONS_MOVED_AFTER, "PATH OPTIONS BODY SERVER", "PATH BODY SERVER OPTIONS");
        assertPlaced(ServerPlacement.OPTIONS_MOVED_AFTER, "PATH OPTIONS SERVER", "PATH SERVER OPTIONS");
        assertPlaced(ServerPlacement.OPTIONS_MOVED_AFTER, "PATH SERVER OPTIONS", "PATH SERVER OPTIONS");
        assertPlaced(ServerPlacement.OPTIONS_MOVED_AFTER, "PATH OPTIONS", "PATH OPTIONS");
        assertPlaced(ServerPlacement.OPTIONS_MOVED_AFTER, "PATH OPTIONS BODY", "PATH BODY OPTIONS");
    }

    private static void assertPlaced(ServerPlacement placement, String given, String expected) {
        List<Argument> arguments = Stream.of(given.split(" "))
                .map(role -> new Argument(Role.valueOf(role), role, null, false, false))
                .collect(Collectors.toList());

        assertEquals(expected, placement.place(arguments).stream()
                .map(argument -> argument.role().name())
                .collect(Collectors.joining(" ")), placement + ": " + given);
    }
}
