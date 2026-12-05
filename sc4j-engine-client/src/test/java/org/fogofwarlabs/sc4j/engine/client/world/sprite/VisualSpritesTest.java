package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Jump;
import org.fogofwarlabs.sc4j.engine.animation.instruction.ShowFrame;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Wait;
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
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelLayer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests loading the sprites of the visual types of a content from sheets held in memory: the sheet a visual names or its own name, the facing rows,
 * the standing frame of the idle animation, a visual without a sheet and the sprite of a unit type's visual.
 */
final class VisualSpritesTest {
    private static final int KNIGHT_FRAMES = 8;
    private static final int KNIGHT_FACINGS = 2;
    private static final int KNIGHT_STANDING_FRAME = 2;
    private static final int SMOKE_FRAMES = 3;
    private static final int GUARD_FRAMES = 2;

    /**
     * Holds sprite sheets by key.
     */
    private static final class SheetProvider implements ResourceProvider {
        private final @NotNull Map<@NotNull ResourceKey, @NotNull SpriteSheet> sheets;

        private SheetProvider() {
            this.sheets = new HashMap<>();
        }

        private @NotNull SpriteSheet add(@NotNull String name, int frameCount) {
            List<SpriteFrame> frames = new ArrayList<>();

            for (int frame = 0; frame < frameCount; frame++) {
                frames.add(new SpriteFrame(0, 0, 1, 1, frame));
            }

            SpriteSheet sheet = new SpriteSheet(1, 1, 0, 0, frames, PixelLayer.ofRgba(new int[frameCount]), null, null);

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
    void load_should_create_the_sprite_of_each_visual_with_a_sheet() throws IOException {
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
        AnimationSet guardSet = new AnimationSet.Builder(ContentId.of("test", "guard")).setAnimation(AnimationKind.IDLE, guardProgram, 0).build();
        ContentRegistry registry = new ContentRegistry();
        SheetProvider provider = new SheetProvider();
        SpriteSheet knightSheet = provider.add("knight", KNIGHT_FRAMES);
        SpriteSheet smokeSheet = provider.add("fx-smoke", SMOKE_FRAMES);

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
        VisualSprites sprites = VisualSprites.load(provider, definition);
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
        Assertions.assertNull(sprites.findSprite(ghost));
        Assertions.assertSame(knightSprite, sprites.findUnitSprite(knightUnit));
        Assertions.assertNull(sprites.findUnitSprite(scout));
    }
}
