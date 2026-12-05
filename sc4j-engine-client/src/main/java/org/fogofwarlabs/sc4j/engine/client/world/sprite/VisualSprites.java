package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.animation.instruction.End;
import org.fogofwarlabs.sc4j.engine.animation.instruction.ShowFrame;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Wait;
import org.fogofwarlabs.sc4j.engine.animation.instruction.WaitRandom;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.display.DetailUtils;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.VisualProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Holds the {@link VisualSprite} of every visual type of a content whose sprite sheet the resources have, the engine default binding of the
 * visuals to their pictures: the sheet is the one the visual type names ({@link VisualProperties#SPRITE_SHEET}, by default the visual's own
 * name) with its detail sheets ({@link DetailUtils#loadSpriteSheets}), the rows are its facings ({@link VisualProperties#FACINGS}), and the
 * standing frame is the first frame the {@link AnimationKind#IDLE} animation of its set shows before it first pauses ({@code 0} without one).
 * A visual type whose sheet the resources do not have has no sprite.
 */
public final class VisualSprites {
    /**
     * Loads the sprites of the visual types of a content.
     *
     * @param resources  the resources with the sprite sheets
     * @param definition the content definition of the games, with the visual types and the unit types that name them
     * @return the created {@link VisualSprites} instance
     * @throws IOException              if a sheet or a detail sheet cannot be read
     * @throws IllegalArgumentException if a sheet has no grid of the visual's facings
     */
    public static @NotNull VisualSprites load(@NotNull ResourceProvider resources, @NotNull ContentDefinition definition) throws IOException {
        Map<VisualType, VisualSprite> sprites = new IdentityHashMap<>();

        for (VisualType type : definition.getTypes(VisualType.KIND).getTypes()) {
            TypeDefinition<VisualType> visual = definition.getDefinition(type);
            String sheetName = visual.get(VisualProperties.SPRITE_SHEET);
            Integer facings = visual.get(VisualProperties.FACINGS);
            DetailSet<SpriteSheet> sheets;

            try {
                sheets = DetailUtils.loadSpriteSheets(resources, VisualProperties.getSpriteSheetKey(type, sheetName != null ? sheetName : ""));
            } catch (ResourceNotFoundException exception) {
                continue;
            }

            int rows = facings != null ? facings : 1;
            int columns = sheets.getResource().getFrameCount() / Math.max(rows, 1);
            int standingFrame = findStandingFrame(visual.get(VisualProperties.ANIMATION_SET));

            sprites.put(type, new VisualSprite(sheets, rows, standingFrame < columns ? standingFrame : 0));
        }

        return new VisualSprites(definition, sprites);
    }

    private static int findStandingFrame(@Nullable AnimationSet set) {
        AnimationProgram program = set != null ? set.getProgram(AnimationKind.IDLE) : null;

        if (set == null || program == null) {
            return 0;
        }

        int position = set.getStartPosition(AnimationKind.IDLE);

        for (int step = 0; step < program.getLength() && position < program.getLength(); step++) {
            AnimationInstruction instruction = program.get(position);

            if (instruction instanceof ShowFrame showFrame) {
                return showFrame.getFrame();
            }

            if (instruction instanceof Wait || instruction instanceof WaitRandom || instruction instanceof End) {
                return 0;
            }

            position = program.getNextPosition(position);
        }

        return 0;
    }


    private final @NotNull ContentDefinition definition;
    private final @NotNull Map<@NotNull VisualType, @NotNull VisualSprite> sprites;

    private VisualSprites(@NotNull ContentDefinition definition, @NotNull Map<@NotNull VisualType, @NotNull VisualSprite> sprites) {
        this.definition = definition;
        this.sprites    = sprites;
    }

    /**
     * Finds the sprite of a visual type.
     *
     * @param type the visual type
     * @return the sprite, or {@code null} for a type without a sheet
     */
    public @Nullable VisualSprite findSprite(@NotNull VisualType type) {
        return this.sprites.get(type);
    }

    /**
     * Finds the sprite of the visual a unit type names ({@link UnitProperties#VISUAL}), for a unit that does not exist yet such as the ghost of
     * a building.
     *
     * @param type the unit type
     * @return the sprite, or {@code null} for a type without visual or a visual without a sheet
     */
    public @Nullable VisualSprite findUnitSprite(@NotNull UnitType type) {
        VisualType visual = this.definition.getDefinition(type).get(UnitProperties.VISUAL);

        return visual != null ? this.sprites.get(visual) : null;
    }
}
