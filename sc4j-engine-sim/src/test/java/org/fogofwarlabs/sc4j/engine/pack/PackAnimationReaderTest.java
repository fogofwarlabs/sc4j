package org.fogofwarlabs.sc4j.engine.pack;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.animation.*;
import org.fogofwarlabs.sc4j.engine.animation.instruction.*;
import org.fogofwarlabs.sc4j.engine.content.definition.VisualProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackManifest;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Tests that a pack's content file reads into an animation library with its kinds, sets, own sprite sheets, labels, keywords and mod
 * instruction types, and that broken animations fail.
 */
final class PackAnimationReaderTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "namespace": "test", "spriteSheets": {"knight": "units/knight.json", "smoke": "fx/smoke.json"},
                                                     "content": "content.json"}
                                                    """;
    private static final @NotNull String CONTENT = """
                                                   {"format": 1, "animationKinds": ["idle", "collapse"], "animationSets": ["knight", "smoke"], "sounds": ["click"],
                                                    "visuals": {"smoke": {"animationSet": "smoke"}}}
                                                   """;
    private static final @NotNull String KNIGHT_ANIMATIONS = """
                                                             "idle": [{"frame": 0}, {"waitRandom": [2, 4]}, {"randomJump": "fidget", "chance": 32}, {"jump": "idle"}],
                                                             "fidget": [{"call": "flourish"}, {"jump": "idle"}],
                                                             "collapse": [{"label": "fall"}, {"frame": 1}, {"sound": "click"}, {"attack": 1}, {"end": true}],
                                                             "flourish": [{"frame": 1}, {"return": true}]
                                                             """;
    private static final @NotNull String SMOKE_DEFINITION = """
                                                            {"layers": [{"role": "color", "image": "smoke.png"}],
                                                             "frameWidth": 2, "frameHeight": 2, "columns": 2, "rows": 1, "anchor": {"x": 1, "y": 1}}
                                                            """;
    private static final int SMOKE_CLIP_ROWS = 2;
    private static final @NotNull String SMOKE_CLIP_DEFINITION = """
                                                                 {"layers": [{"role": "color", "image": "smoke.png"}],
                                                                  "frameWidth": 2, "frameHeight": 2, "columns": 2, "rows": 2, "anchor": {"x": 1, "y": 1},
                                                                  "animations": {"collapse": [{"frame": 1}, {"end": true}]}}
                                                                 """;

    /**
     * A mod instruction that ends the program, read from {@code {"vanish": true}}.
     */
    private static final class Vanish extends AnimationInstruction {
        @Override
        public @NotNull AnimationStep execute(@NotNull AnimationContext context) {
            return AnimationStep.END;
        }
    }

    /**
     * Reads {@link Vanish}.
     */
    private static final class VanishType implements PackInstructionType {
        private final @NotNull String keyword;

        private VanishType(@NotNull String keyword) {
            this.keyword = keyword;
        }

        @Override
        public @NotNull String getKeyword() {
            return this.keyword;
        }

        @Override
        public @NotNull AnimationInstruction read(@NotNull PackInstructionReader reader) throws IOException {
            reader.requireTrueValue();

            return new Vanish();
        }
    }

    @Test
    void read_should_resolve_animation_names_inline_labels_and_content_ids(@TempDir @NotNull Path folder) throws IOException {
        ContentRegistry registry = new ContentRegistry();
        PackContent content;

        writePack(folder, CONTENT, KNIGHT_ANIMATIONS);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            content = PackContentReader.read(pack, registry);
        }

        AnimationLibrary library = content.findAnimations();

        Assertions.assertNotNull(library);

        AnimationSet knight = library.getSets().get(ContentId.of("test", "knight"));
        AnimationSet smoke = library.getSets().get(ContentId.of("test", "smoke"));
        AnimationKind idle = AnimationKind.IDLE;
        AnimationKind collapse = library.getKinds().find(ContentId.of("test", "collapse"));
        AnimationProgram program = knight.findProgram(idle);
        VisualType smokeVisual = content.require(VisualType.KIND, ContentId.of("test", "smoke"));

        Assertions.assertNotNull(collapse);
        Assertions.assertNotNull(program);
        Assertions.assertEquals(List.of(knight, smoke), library.getSets().getTypes());
        Assertions.assertSame(program, library.getPrograms().get(ContentId.of("test", "knight")));
        Assertions.assertNull(smoke.findProgram(idle));
        Assertions.assertEquals(0, knight.getStartPosition(idle));
        Assertions.assertEquals(6, knight.getStartPosition(collapse));
        Assertions.assertEquals(0, ((Jump) program.get(5)).getTargetPosition());
        Assertions.assertInstanceOf(WaitRandom.class, program.get(1));
        Assertions.assertEquals(4, ((RandomJump) program.get(2)).getTargetPosition());
        Assertions.assertEquals(32, ((RandomJump) program.get(2)).getChance());
        Assertions.assertEquals(10, ((Call) program.get(4)).getTargetPosition());
        Assertions.assertEquals(6, program.findLabel("fall").getPosition());
        Assertions.assertSame(content.require(SoundType.KIND, ContentId.of("test", "click")), ((PlaySound) program.get(7)).getSound());
        Assertions.assertEquals(1, ((FireWeapon) program.get(8)).getMountIndex());
        Assertions.assertSame(End.INSTANCE, program.get(9));
        Assertions.assertEquals(1, ((ShowFrame) program.get(10)).getFrame());
        Assertions.assertSame(Return.INSTANCE, program.get(11));
        Assertions.assertSame(smoke, content.getDefinition(smokeVisual).get(VisualProperties.ANIMATION_SET), "the visual names its set by id");

        content.register(registry);

        Assertions.assertSame(library, registry.build().getAnimations());
    }

    @Test
    void read_should_bind_engine_kind_names_to_the_engine_kinds(@TempDir @NotNull Path folder) throws IOException {
        PackContent content;

        writePack(folder, "{\"format\": 1, \"animationKinds\": [\"idle\", \"collapse\"], \"animationSets\": [\"knight\"]}",
                  "\"idle\": [{\"frame\": 0}, {\"end\": true}], \"walk\": [{\"frame\": 1}, {\"end\": true}], \"collapse\": [{\"end\": true}]");

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            content = PackContentReader.read(pack, new ContentRegistry());
        }

        AnimationLibrary library = content.findAnimations();

        Assertions.assertNotNull(library);

        AnimationSet knight = library.getSets().get(ContentId.of("test", "knight"));
        List<AnimationKind> engineKinds = AnimationKind.getEngineKinds();

        Assertions.assertEquals(engineKinds, library.getKinds().getTypes().subList(0, engineKinds.size()));
        Assertions.assertEquals(ContentId.of("test", "collapse"), library.getKinds().get(engineKinds.size()).getId());
        Assertions.assertNull(library.getKinds().find(ContentId.of("test", "idle")));
        Assertions.assertEquals(0, knight.getStartPosition(AnimationKind.IDLE));
        Assertions.assertEquals(2, knight.getStartPosition(AnimationKind.WALK));
        Assertions.assertFalse(knight.contains(AnimationKind.ATTACK));
    }

    @Test
    void read_should_take_the_sprite_sheet_a_set_names(@TempDir @NotNull Path folder) throws IOException {
        PackContent content;

        writePack(folder, "{\"format\": 1, \"animationKinds\": [\"idle\"], \"animationSets\": {\"guard\": {\"spriteSheet\": \"knight\"}}}",
                  "\"idle\": [{\"frame\": 0}, {\"end\": true}]");

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            content = PackContentReader.read(pack, new ContentRegistry());
        }

        AnimationLibrary library = content.findAnimations();

        Assertions.assertNotNull(library);
        Assertions.assertEquals(ContentId.of("test", "guard"), library.getSets().get(0).getId());
        Assertions.assertEquals(2, library.getPrograms().get(0).getLength());
    }

    @Test
    void read_should_give_the_clips_of_own_sprite_sheets_their_sheet_and_rows(@TempDir @NotNull Path folder) throws IOException {
        PackContent content;

        writePack(folder, "{\"format\": 1, \"animationKinds\": [\"collapse\"], \"animationSets\": " +
                          "{\"guard\": {\"spriteSheets\": [\"knight\", \"smoke\"]}}}", "\"idle\": [{\"frame\": 0}, {\"end\": true}]");
        Files.writeString(folder.resolve("fx/smoke.json"), SMOKE_CLIP_DEFINITION, StandardCharsets.UTF_8);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            content = PackContentReader.read(pack, new ContentRegistry());
        }

        AnimationLibrary library = content.findAnimations();

        Assertions.assertNotNull(library);

        AnimationSet guard = library.getSets().get(0);
        AnimationClip idle = guard.findClip(AnimationKind.IDLE);
        AnimationClip collapse = guard.findClip(library.getKinds().get(ContentId.of("test", "collapse")));

        Assertions.assertNotNull(idle);
        Assertions.assertNotNull(collapse);
        Assertions.assertEquals(ResourceKey.of("knight"), idle.findSheet());
        Assertions.assertEquals(1, idle.getFacings());
        Assertions.assertEquals(ContentId.of("test", "guard/0"), idle.getProgram().getId());
        Assertions.assertEquals(ResourceKey.of("smoke"), collapse.findSheet());
        Assertions.assertEquals(SMOKE_CLIP_ROWS, collapse.getFacings());
        Assertions.assertEquals(ContentId.of("test", "guard/1"), collapse.getProgram().getId());
    }

    @Test
    void read_should_reject_invalid_animation_sections_and_instructions(@TempDir @NotNull Path folder) throws IOException {
        Map<String, String> animations = Map.of("unknown keyword", "\"idle\": [{\"fly\": 1}]",
                                                "two keywords", "\"idle\": [{\"frame\": 0, \"wait\": 1}]",
                                                "unknown label", "\"idle\": [{\"jump\": \"nowhere\"}]",
                                                "frame outside the sheet", "\"idle\": [{\"frame\": 2}, {\"end\": true}]",
                                                "empty animation", "\"idle\": []",
                                                "zero wait", "\"idle\": [{\"wait\": 0}, {\"end\": true}]",
                                                "label defined twice", "\"idle\": [{\"label\": \"idle\"}, {\"end\": true}]",
                                                "unknown sound", "\"idle\": [{\"sound\": \"bang\"}, {\"end\": true}]",
                                                "label after the end", "\"idle\": [{\"end\": true}, {\"label\": \"late\"}]",
                                                "chance out of range", "\"idle\": [{\"randomJump\": \"idle\", \"chance\": 300}]");
        Map<String, String> contents = Map.of("missing sprite sheet", "{\"format\": 1, \"animationSets\": [\"ghost\"]}",
                                              "kind listed twice", "{\"format\": 1, \"animationKinds\": [\"idle\", \"idle\"]}",
                                              "set in another namespace", "{\"format\": 1, \"animationSets\": [\"other:knight\"]}",
                                              "set listed twice", "{\"format\": 1, \"animationSets\": [\"knight\", \"knight\"]}",
                                              "unknown set field", "{\"format\": 1, \"animationSets\": {\"knight\": {\"sheet\": \"knight\"}}}",
                                              "one and own sheets", "{\"format\": 1, \"animationSets\": {\"knight\": {\"spriteSheet\": \"knight\", \"spriteSheets\": []}}}",
                                              "kind in two own sheets", "{\"format\": 1, \"animationSets\": {\"knight\": {\"spriteSheets\": [\"knight\", \"knight\"]}}}",
                                              "unknown visual set", "{\"format\": 1, \"visuals\": {\"smoke\": {\"animationSet\": \"smoke\"}}}");

        for (Map.Entry<String, String> entry : animations.entrySet()) {
            this.assertBroken(folder.resolve(entry.getKey().replace(' ', '_')), CONTENT, entry.getValue(), entry.getKey());
        }

        for (Map.Entry<String, String> entry : contents.entrySet()) {
            this.assertBroken(folder.resolve(entry.getKey().replace(' ', '_')), entry.getValue(), KNIGHT_ANIMATIONS, entry.getKey());
        }
    }

    @Test
    void read_should_add_mod_instruction_types_and_reject_used_keywords(@TempDir @NotNull Path folder) throws IOException {
        writePack(folder, CONTENT, "\"idle\": [{\"frame\": 0}, {\"vanish\": true}]");

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            AnimationLibrary library = PackContentReader.read(pack, new ContentRegistry(), List.of(new VanishType("vanish"))).findAnimations();

            Assertions.assertNotNull(library);
            Assertions.assertInstanceOf(Vanish.class, library.getPrograms().get(0).get(1));

            List<PackInstructionType> engineKeyword = List.of(new VanishType("wait"));
            List<PackInstructionType> labelKeyword = List.of(new VanishType("label"));

            Assertions.assertThrows(IOException.class, () -> PackContentReader.read(pack, new ContentRegistry()));
            Assertions.assertThrows(IllegalArgumentException.class, () -> PackContentReader.read(pack, new ContentRegistry(), engineKeyword));
            Assertions.assertThrows(IllegalArgumentException.class, () -> PackContentReader.read(pack, new ContentRegistry(), labelKeyword));
        }
    }

    private void assertBroken(@NotNull Path folder, @NotNull String content, @NotNull String knightAnimations, @NotNull String name) throws IOException {
        writePack(folder, content, knightAnimations);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            Assertions.assertThrows(IOException.class, () -> PackContentReader.read(pack, new ContentRegistry()), name);
        }
    }

    private static void writePack(@NotNull Path folder, @NotNull String content, @NotNull String knightAnimations) throws IOException {
        Files.createDirectories(folder.resolve("units"));
        Files.createDirectories(folder.resolve("fx"));
        Files.writeString(folder.resolve(PackManifest.FILE_NAME), MANIFEST, StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("content.json"), content, StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("units/knight.json"), """
                                                               {"layers": [{"role": "color", "image": "knight.png"}],
                                                                "frameWidth": 2, "frameHeight": 2, "columns": 2, "rows": 1, "anchor": {"x": 1, "y": 1},
                                                                "animations": {%s}}
                                                               """.formatted(knightAnimations), StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("fx/smoke.json"), SMOKE_DEFINITION, StandardCharsets.UTF_8);
    }
}
