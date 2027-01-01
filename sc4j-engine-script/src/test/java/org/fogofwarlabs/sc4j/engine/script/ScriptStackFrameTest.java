package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that the frames of a script stack are read with their function, file, line and column, and that lines without a position are skipped.
 */
final class ScriptStackFrameTest {
    private static void assertFrame(@Nullable String functionName, @NotNull String fileName, int line, int column, @NotNull ScriptStackFrame frame) {
        Assertions.assertEquals(functionName, frame.findFunctionName());
        Assertions.assertEquals(fileName, frame.getFileName());
        Assertions.assertEquals(line, frame.getLine());
        Assertions.assertEquals(column, frame.getColumn());
    }


    @Test
    void parse_should_read_the_frames_from_the_innermost_on() {
        List<ScriptStackFrame> frames = ScriptStackFrame.parse("""
                                                                   at broken.js:3:14
                                                                   at fail (lib/throw.js:2:7)
                                                                   at <anonymous> (main.js:10:1)
                                                               """);

        Assertions.assertEquals(3, frames.size());
        assertFrame(null, "broken.js", 3, 14, frames.get(0));
        assertFrame("fail", "lib/throw.js", 2, 7, frames.get(1));
        assertFrame("<anonymous>", "main.js", 10, 1, frames.get(2));
    }

    @Test
    void parse_should_read_names_with_parentheses_and_colons() {
        List<ScriptStackFrame> frames = ScriptStackFrame.parse("""
                                                                   at on (unit (main.js:1:2)
                                                                   at start (copy (1).js:3:4)
                                                                   at copy (1).js:5:6
                                                                   at load (mod:core.js:7:8)
                                                               """);

        Assertions.assertEquals(4, frames.size());
        assertFrame("on (unit", "main.js", 1, 2, frames.get(0));
        assertFrame("start", "copy (1).js", 3, 4, frames.get(1));
        assertFrame(null, "copy (1).js", 5, 6, frames.get(2));
        assertFrame("load", "mod:core.js", 7, 8, frames.get(3));
    }

    @Test
    void parse_should_skip_lines_without_a_position() {
        List<ScriptStackFrame> frames = ScriptStackFrame.parse("""
                                                               Error: failed (main.js:1:1)
                                                                   at forEach (native)
                                                                   at call (missing)
                                                                   at run (main.js)
                                                                   at
                                                                   at late (main.js:99999999999:1)
                                                                   at end (main.js:4:5)
                                                               """);

        Assertions.assertEquals(1, frames.size());
        assertFrame("end", "main.js", 4, 5, frames.getFirst());
        Assertions.assertTrue(ScriptStackFrame.parse("").isEmpty());
    }
}
