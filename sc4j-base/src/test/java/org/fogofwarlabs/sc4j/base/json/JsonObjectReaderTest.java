package org.fogofwarlabs.sc4j.base.json;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Tests the typed field reads of a JSON object, their defaults and the path and kind of each field failure.
 */
final class JsonObjectReaderTest {
    private static final @NotNull String LOCATION = "units.json";
    private static final @NotNull String CONTENTS = """
                                                    {"name": "marine", "hitPoints": 40, "big": 9999999999, "flying": false, "tags": ["ground", "bio"],
                                                     "sounds": {"ready": "ready.wav"}, "weapon": {"range": 4}, "scale": 1.5, "huge": 1e60, "nothing": null}
                                                    """;

    private static @NotNull JsonObjectReader parse() throws IOException {
        return JsonObjectReader.parse(CONTENTS.getBytes(StandardCharsets.UTF_8), LOCATION);
    }

    private static @NotNull ByteBuffer toBuffer(@NotNull String text) {
        return ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8)).asReadOnlyBuffer();
    }

    private static void assertFailure(@NotNull JsonFieldProblem problem, @NotNull String path, @NotNull Executable read) {
        JsonFieldException exception = Assertions.assertThrows(JsonFieldException.class, read);

        Assertions.assertEquals(problem, exception.getProblem(), exception.getMessage());
        Assertions.assertEquals(path, exception.getPath(), exception.getMessage());
        Assertions.assertTrue(exception.getMessage().startsWith(path + ": "), exception.getMessage());
    }

    @Test
    void typed_reads_should_return_the_field_values_and_defaults() throws IOException {
        JsonObjectReader unit = parse();

        Assertions.assertEquals("marine", unit.getText("name"));
        Assertions.assertEquals(40, unit.getInt("hitPoints"));
        Assertions.assertEquals(9999999999L, unit.getLong("big"));
        Assertions.assertEquals(1.5f, unit.getFloat("scale"));
        Assertions.assertEquals(40, unit.getFloat("hitPoints"));
        Assertions.assertFalse(unit.getBoolean("flying"));
        Assertions.assertEquals(List.of("ground", "bio"), unit.getTextList("tags"));
        Assertions.assertEquals(Map.of("ready", "ready.wav"), unit.getTextMap("sounds"));
        Assertions.assertEquals(4, unit.getObject("weapon").getInt("range"));
        Assertions.assertEquals(7, unit.getInt("armor", 7));
        Assertions.assertEquals(0.5f, unit.getFloat("armor", 0.5f));
        Assertions.assertTrue(unit.getBoolean("nothing", true));
        Assertions.assertNull(unit.findText("nothing"));
        Assertions.assertNull(unit.findLong("armor"));
        Assertions.assertNull(unit.findBoolean("armor"));
        Assertions.assertNull(unit.findObject("armor"));
        Assertions.assertNull(unit.findArray("armor"));
        Assertions.assertEquals(List.of(), unit.getArray("armor"));
    }

    @Test
    void field_failures_should_name_the_path_and_the_problem() throws IOException {
        JsonObjectReader unit = parse();

        assertFailure(JsonFieldProblem.MISSING, "units.json.armor", () -> unit.getInt("armor"));
        assertFailure(JsonFieldProblem.MISSING, "units.json.nothing", () -> unit.getText("nothing"));
        assertFailure(JsonFieldProblem.TYPE, "units.json.name", () -> unit.getInt("name"));
        assertFailure(JsonFieldProblem.VALUE, "units.json.big", () -> unit.getInt("big"));
        assertFailure(JsonFieldProblem.MISSING, "units.json.armor", () -> unit.getFloat("armor"));
        assertFailure(JsonFieldProblem.TYPE, "units.json.name", () -> unit.getFloat("name", 1));
        assertFailure(JsonFieldProblem.VALUE, "units.json.huge", () -> unit.getFloat("huge"));
        assertFailure(JsonFieldProblem.TYPE, "units.json.tags[1]",
                      () -> JsonObjectReader.of(Map.of("tags", List.of("a", 1L)), LOCATION).getTextList("tags"));
        assertFailure(JsonFieldProblem.TYPE, "units.json.weapon.range", () -> unit.getObject("weapon").getText("range"));
        assertFailure(JsonFieldProblem.TYPE, "units.json.flying", () -> unit.findArray("flying"));
    }

    @Test
    void a_field_no_read_asked_for_should_be_refused_by_its_path() throws IOException {
        JsonObjectReader weapon = JsonObjectReader.parse("{\"range\": 4, \"dmage\": 6, \"cooldown\": null}".getBytes(StandardCharsets.UTF_8), LOCATION);

        weapon.getInt("range");
        weapon.getInt("damage", 0);

        Assertions.assertEquals(List.of("dmage", "cooldown"), weapon.getUnreadNames());
        assertFailure(JsonFieldProblem.UNKNOWN, "units.json.dmage", weapon::checkNoOtherFields);

        weapon.has("dmage");
        weapon.findText("cooldown");

        Assertions.assertEquals(List.of(), weapon.getUnreadNames());
        Assertions.assertDoesNotThrow(weapon::checkNoOtherFields);
    }

    @Test
    void a_root_without_a_location_should_name_its_fields_alone() throws IOException {
        JsonObjectReader root = JsonObjectReader.of(Map.of("images", Map.of()), "");
        JsonFieldException exception = Assertions.assertThrows(JsonFieldException.class, () -> root.getObject("images").getText("icon"));

        Assertions.assertEquals("images.icon", exception.getPath());
        Assertions.assertEquals("images.icon: " + exception.getDetail(), exception.getMessage());
    }

    @Test
    void parse_should_reject_contents_that_are_not_a_json_object() {
        Assertions.assertThrows(IOException.class, () -> JsonObjectReader.parse("{".getBytes(StandardCharsets.UTF_8), LOCATION));
        Assertions.assertThrows(JsonFieldException.class, () -> JsonObjectReader.parse("[]".getBytes(StandardCharsets.UTF_8), LOCATION));
        Assertions.assertThrows(JsonFieldException.class, () -> JsonObjectReader.parseArray("{}".getBytes(StandardCharsets.UTF_8), LOCATION));
    }

    @Test
    void parse_should_read_a_buffer_as_it_reads_a_byte_array() throws IOException {
        ByteBuffer contents = toBuffer(CONTENTS);
        JsonObjectReader unit = JsonObjectReader.parse(contents, LOCATION);
        IOException invalid = Assertions.assertThrows(IOException.class, () -> JsonObjectReader.parse(toBuffer("{"), LOCATION));

        Assertions.assertEquals("marine", unit.getText("name"));
        Assertions.assertEquals(4, unit.getObject("weapon").getInt("range"));
        Assertions.assertEquals(0, contents.position());
        Assertions.assertEquals(List.of("ground", "bio"), JsonObjectReader.parseArray(toBuffer("[\"ground\", \"bio\"]"), LOCATION));
        Assertions.assertTrue(invalid.getMessage().startsWith(LOCATION + ": invalid JSON: "), invalid.getMessage());
        Assertions.assertThrows(JsonFieldException.class, () -> JsonObjectReader.parse(toBuffer("[]"), LOCATION));
        Assertions.assertThrows(JsonFieldException.class, () -> JsonObjectReader.parseArray(toBuffer("{}"), LOCATION));
    }
}
