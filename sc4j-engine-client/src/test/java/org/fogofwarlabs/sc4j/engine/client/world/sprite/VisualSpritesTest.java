package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Jump;
import org.fogofwarlabs.sc4j.engine.animation.instruction.ShowFrame;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Wait;
import org.fogofwarlabs.sc4j.engine.client.render.CanvasPoolScenario;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.material.MaterialSelector;
import org.fogofwarlabs.sc4j.engine.client.render.material.StandardMaterials;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPool;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentEntry;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextureOptions;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.VisualProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.resource.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tests that {@link VisualSprites} opens the sprite of each visual type with a sheet: sheet names, facings, idle standing frames, unit visuals
 * and the selected material, the sprites of clips with their own sheets, the sampling of the sheets, and closes the pool entries of its
 * sheets, also when opening fails.
 */
final class VisualSpritesTest {
    private static final int KNIGHT_FRAMES = 8;
    private static final int KNIGHT_FACINGS = 2;
    private static final int KNIGHT_STANDING_FRAME = 2;
    private static final int SMOKE_FRAMES = 3;
    private static final int GUARD_FRAMES = 2;
    private static final int GUARD_WALK_FRAMES = 6;
    private static final int GUARD_WALK_FACINGS = 3;
    private static final int UNEVEN_WALK_FACINGS = 4;
    private static final int TRACKED_SHEETS = 4;

    /**
     * Holds sprite sheets by key.
     */
    private static final class SheetProvider implements ResourceProvider {
        private final @NotNull Map<@NotNull ResourceKey, @NotNull SpriteSheet> sheets;

        private SheetProvider() {
            this.sheets = new HashMap<>();
        }

        private @NotNull SpriteSheet add(@NotNull String name, int frameCount) {
            return this.add(name, frameCount, 1);
        }

        private @NotNull SpriteSheet add(@NotNull String name, int frameCount, int frameSize) {
            int width = frameCount * frameSize;
            SpriteLayout.Builder layout = new SpriteLayout.Builder(frameSize, frameSize, width, frameSize);

            for (int frame = 0; frame < frameCount; frame++) {
                layout.addFrame(new SpriteFrame(0, 0, frameSize, frameSize, frame * frameSize, 0));
            }

            SheetLayer color = SheetLayer.of(LayerRoles.COLOR, PixelStorage.ofRgba(width, frameSize, new int[width * frameSize]));
            SpriteSheet sheet = new SpriteSheet(layout.build(), List.of(color));

            this.sheets.put(ResourceKey.of(name), sheet);

            return sheet;
        }

        @Override
        public <T> @NotNull T load(@NotNull ResourceType<T> type, @NotNull ResourceKey key) throws IOException {
            SpriteSheet sheet = type == ResourceTypes.SPRITE_SHEET ? this.sheets.get(key) : null;

            if (sheet == null) {
                throw ResourceNotFoundException.create(type, key);
            }

            return type.cast(sheet);
        }
    }

    @Test
    void open_should_create_the_sprite_of_each_visual_with_a_sheet() throws IOException {
        VisualType knight = new VisualType(ContentId.of("test", "knight"));
        VisualType smoke = new VisualType(ContentId.of("test", "smoke"));
        VisualType guard = new VisualType(ContentId.of("test", "guard"));
        VisualType ghost = new VisualType(ContentId.of("test", "ghost"));
        UnitType knightUnit = new UnitType(ContentId.of("test", "knight"));
        UnitType scout = new UnitType(ContentId.of("test", "scout"));
        List<AnimationInstruction> knightIdle = List.of(new ShowFrame(KNIGHT_STANDING_FRAME), new Wait(1), new ShowFrame(3), new Jump(0));
        List<AnimationInstruction> guardIdle = List.of(new Wait(2), new ShowFrame(1), new Jump(0));
        AnimationProgram knightProgram = new AnimationProgram(ContentId.of("test", "knight"), knightIdle, List.of());
        AnimationProgram guardProgram = new AnimationProgram(ContentId.of("test", "guard"), guardIdle, List.of());
        AnimationSet knightSet = new AnimationSet.Builder(ContentId.of("test", "knight")).setAnimation(AnimationKind.IDLE, knightProgram, 0).build();
        AnimationSet guardSet = new AnimationSet.Builder(ContentId.of("test", "guard"))
                .setAnimation(AnimationKind.IDLE, guardProgram, 0)
                .setAnimation(AnimationKind.WALK, guardProgram, 0, ResourceKey.of("guard-walk"), GUARD_WALK_FACINGS)
                .build();
        ContentRegistry registry = new ContentRegistry();
        SheetProvider provider = new SheetProvider();
        SpriteSheet knightSheet = provider.add("knight", KNIGHT_FRAMES);
        SpriteSheet smokeSheet = provider.add("fx-smoke", SMOKE_FRAMES);

        SpriteSheet guardWalkSheet = provider.add("guard-walk", GUARD_WALK_FRAMES);

        provider.add("guard", GUARD_FRAMES);

        registry.setAnimations(new AnimationLibrary(List.of(), List.of(knightProgram, guardProgram), List.of(knightSet, guardSet)));
        registry.register(knight, new TypeDefinition.Builder<>(VisualType.KIND).set(VisualProperties.FACINGS, KNIGHT_FACINGS)
                                                                               .set(VisualProperties.ANIMATION_SET, knightSet)
                                                                               .build());
        registry.register(smoke, new TypeDefinition.Builder<>(VisualType.KIND).set(VisualProperties.SPRITE_SHEET, "fx-smoke").build());
        registry.register(guard, new TypeDefinition.Builder<>(VisualType.KIND).set(VisualProperties.ANIMATION_SET, guardSet).build());
        registry.register(ghost);
        registry.register(knightUnit, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.VISUAL, knight).build());
        registry.register(scout);

        ContentDefinition definition = registry.build();

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1))) {
            VisualSprites sprites = VisualSprites.open(provider, definition, residency.getPool(), MaterialSelector.STANDARD);
            VisualSprite knightSprite = sprites.findSprite(knight);
            VisualSprite smokeSprite = sprites.findSprite(smoke);
            VisualSprite guardSprite = sprites.findSprite(guard);

            Assertions.assertNotNull(knightSprite);
            Assertions.assertNotNull(smokeSprite);
            Assertions.assertNotNull(guardSprite);
            Assertions.assertSame(knightSheet, knightSprite.getSheet());
            Assertions.assertEquals(KNIGHT_FACINGS, knightSprite.getRowCount());
            Assertions.assertEquals(KNIGHT_FRAMES / KNIGHT_FACINGS, knightSprite.getColumnCount());
            Assertions.assertEquals(KNIGHT_STANDING_FRAME, knightSprite.selectStandingFrame());
            Assertions.assertSame(smokeSheet, smokeSprite.getSheet());
            Assertions.assertEquals(1, smokeSprite.getRowCount());
            Assertions.assertEquals(0, smokeSprite.selectStandingFrame());
            Assertions.assertEquals(0, guardSprite.selectStandingFrame());

            VisualSprite guardWalkSprite = sprites.findSprite(guard, AnimationKind.WALK);

            Assertions.assertNotNull(guardWalkSprite);
            Assertions.assertSame(guardWalkSheet, guardWalkSprite.getSheet());
            Assertions.assertEquals(GUARD_WALK_FACINGS, guardWalkSprite.getRowCount());
            Assertions.assertSame(guardSprite, sprites.findSprite(guard, AnimationKind.IDLE));
            Assertions.assertSame(guardSprite, sprites.findSprite(guard, AnimationKind.ATTACK));
            Assertions.assertSame(knightSprite, sprites.findSprite(knight, AnimationKind.WALK));
            Assertions.assertNull(sprites.findSprite(ghost));
            Assertions.assertSame(knightSprite, sprites.findUnitSprite(knightUnit));
            Assertions.assertNull(sprites.findUnitSprite(scout));
            Assertions.assertSame(residency.getPool(), sprites.getPool());
            Assertions.assertSame(StandardMaterials.COLOR, knightSprite.getMaterial());
            Assertions.assertEquals(TRACKED_SHEETS, residency.getPool().getEntries().size());

            sprites.close();

            Assertions.assertTrue(residency.getPool().getEntries().isEmpty(), "closing the sprites closes their pool entries");
            Assertions.assertNull(sprites.findSprite(knight));
        }
    }

    @Test
    void open_should_sample_enlarged_sheets_linearly_unless_the_caller_chooses() throws IOException {
        VisualType smoke = new VisualType(ContentId.of("test", "smoke"));
        ContentRegistry registry = new ContentRegistry();
        SheetProvider provider = new SheetProvider();
        SheetTextureOptions sharp = SheetTextureOptions.of(TextureSampling.PICTURE);

        provider.add("smoke", SMOKE_FRAMES);
        registry.register(smoke, new TypeDefinition.Builder<>(VisualType.KIND).set(VisualProperties.SPRITE_SHEET, "smoke").build());

        ContentDefinition definition = registry.build();

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1))) {
            VisualSprites sprites = VisualSprites.open(provider, definition, residency.getPool(), MaterialSelector.STANDARD);
            VisualSprite smooth = sprites.findSprite(smoke);

            Assertions.assertNotNull(smooth);
            Assertions.assertEquals(TextureSampling.LINEAR, smooth.getSheets().getResource().getOptions().getSampling());

            sprites.close();

            VisualSprite chosen = VisualSprites.open(provider, definition, residency.getPool(), MaterialSelector.STANDARD, sharp).findSprite(smoke);

            Assertions.assertNotNull(chosen);
            Assertions.assertSame(sharp, chosen.getSheets().getResource().getOptions());
        }
    }

    @Test
    void open_should_leave_the_pool_as_it_was_when_a_sheet_with_a_detail_is_tracked_with_other_options() throws IOException {
        VisualType smoke = new VisualType(ContentId.of("test", "smoke"));
        ContentRegistry registry = new ContentRegistry();
        SheetProvider provider = new SheetProvider();
        SheetTextureOptions sharp = SheetTextureOptions.of(TextureSampling.PICTURE);

        provider.add("smoke", SMOKE_FRAMES);
        provider.add("smoke-2x", SMOKE_FRAMES, 2);
        registry.register(smoke, new TypeDefinition.Builder<>(VisualType.KIND).set(VisualProperties.SPRITE_SHEET, "smoke").build());

        ContentDefinition definition = registry.build();

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1))) {
            ResidencyPool pool = residency.getPool();
            VisualSprites sprites = VisualSprites.open(provider, definition, pool, MaterialSelector.STANDARD);
            Set<ResidentEntry> entries = Set.copyOf(pool.getEntries());

            Assertions.assertEquals(2, entries.size());
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> VisualSprites.open(provider, definition, pool, MaterialSelector.STANDARD, sharp));
            Assertions.assertEquals(entries, pool.getEntries());

            sprites.close();

            Assertions.assertTrue(pool.getEntries().isEmpty());
        }
    }

    @Test
    void open_should_close_the_tracked_sheets_when_a_clip_sheet_has_no_grid_of_its_facings() {
        VisualType guard = new VisualType(ContentId.of("test", "guard"));
        List<AnimationInstruction> guardIdle = List.of(new ShowFrame(0), new Wait(1), new Jump(0));
        AnimationProgram guardProgram = new AnimationProgram(ContentId.of("test", "guard"), guardIdle, List.of());
        AnimationSet guardSet = new AnimationSet.Builder(ContentId.of("test", "guard"))
                .setAnimation(AnimationKind.IDLE, guardProgram, 0)
                .setAnimation(AnimationKind.WALK, guardProgram, 0, ResourceKey.of("guard-walk"), UNEVEN_WALK_FACINGS)
                .build();
        ContentRegistry registry = new ContentRegistry();
        SheetProvider provider = new SheetProvider();

        provider.add("guard", GUARD_FRAMES);
        provider.add("guard-walk", GUARD_WALK_FRAMES);
        registry.setAnimations(new AnimationLibrary(List.of(), List.of(guardProgram), List.of(guardSet)));
        registry.register(guard, new TypeDefinition.Builder<>(VisualType.KIND).set(VisualProperties.ANIMATION_SET, guardSet).build());

        ContentDefinition definition = registry.build();

        try (CanvasPoolScenario residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1))) {
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> VisualSprites.open(provider, definition, residency.getPool(), MaterialSelector.STANDARD));
            Assertions.assertTrue(residency.getPool().getEntries().isEmpty(), "a failed open closes the pool entries it tracked");
        }
    }
}
