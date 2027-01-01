package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.animation.AnimationClip;
import org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.animation.instruction.End;
import org.fogofwarlabs.sc4j.engine.animation.instruction.ShowFrame;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Wait;
import org.fogofwarlabs.sc4j.engine.animation.instruction.WaitRandom;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.display.DetailUtils;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.material.MaterialSelector;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPool;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentSheet;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextureOptions;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.VisualProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;

/**
 * Holds the {@link VisualSprite}s of the visual types of a content whose sprite sheets the resources have. A visual's sheet is the one the
 * visual type names ({@link VisualProperties#SPRITE_SHEET}, by default the visual's own name) with its detail sheets
 * ({@link DetailUtils#loadSpriteSheets}), the rows are its facings ({@link VisualProperties#FACINGS}); a clip of the visual's set with its own
 * sheet ({@link AnimationClip#findSheet()}) has a sprite of that sheet with the clip's facings. The standing frame of a sprite is the first frame
 * its clip shows before it first pauses, the {@link AnimationKind#IDLE} clip for the visual's sheet, {@code 0} without one.
 * <p>
 * Each sheet and its detail sheets are tracked once in a residency pool ({@link ResidencyPool#trackSheet}), by default sampled as
 * {@link TextureSampling#LINEAR}, and their textures are uploaded when they are first drawn; each sprite's material is picked by a selector.
 * The owner closes the sprites when they are no longer drawn ({@link #close()}), which closes their pool entries.
 */
public final class VisualSprites implements AutoCloseable {
    /**
     * The options of sheets tracked without options of their own: every level, sampled as {@link TextureSampling#LINEAR}.
     */
    public static final @NotNull SheetTextureOptions DEFAULT_OPTIONS = SheetTextureOptions.of(TextureSampling.LINEAR);

    /**
     * Opens the sprites of the visual types of a content with the {@link #DEFAULT_OPTIONS}.
     *
     * @param resources  the resources with the sprite sheets
     * @param definition the content definition of the games, with the visual types and the unit types that name them
     * @param pool       the pool the sheets are tracked in
     * @param selector   picks the material of each sheet, such as {@link MaterialSelector#STANDARD}
     * @return the created {@link VisualSprites} instance
     * @throws IOException              if a sheet or a detail sheet cannot be read
     * @throws IllegalArgumentException if a sheet has no grid of the visual's or the clip's facings, or the pool tracks it with other options
     * @throws IllegalStateException    if the pool is closed or a tracked sheet is not loaded
     */
    public static @NotNull VisualSprites open(@NotNull ResourceProvider resources, @NotNull ContentDefinition definition, @NotNull ResidencyPool pool,
                                              @NotNull MaterialSelector selector) throws IOException {
        return open(resources, definition, pool, selector, DEFAULT_OPTIONS);
    }

    /**
     * Opens the sprites of the visual types of a content: loads their sheets and the sheets of their clips and tracks them in a pool. If a sheet
     * fails, the pool entries of the sheets tracked so far are closed.
     *
     * @param resources  the resources with the sprite sheets
     * @param definition the content definition of the games, with the visual types and the unit types that name them
     * @param pool       the pool the sheets are tracked in
     * @param selector   picks the material of each sheet, such as {@link MaterialSelector#STANDARD}
     * @param options    how the sheets become textures, such as {@link TextureSampling#PICTURE} for pixel art
     * @return the created {@link VisualSprites} instance
     * @throws IOException              if a sheet or a detail sheet cannot be read
     * @throws IllegalArgumentException if a sheet has no grid of the visual's or the clip's facings, or the pool tracks it with other options
     * @throws IllegalStateException    if the pool is closed or a tracked sheet is not loaded
     */
    public static @NotNull VisualSprites open(@NotNull ResourceProvider resources, @NotNull ContentDefinition definition, @NotNull ResidencyPool pool,
                                              @NotNull MaterialSelector selector, @NotNull SheetTextureOptions options) throws IOException {
        Map<ResourceKey, DetailSet<ResidentSheet>> tracked = new LinkedHashMap<>();
        Map<VisualType, AnimationSet> sets = new IdentityHashMap<>();
        Map<VisualType, VisualSprite> sheetSprites = new IdentityHashMap<>();
        Map<VisualType, VisualSprite> standingSprites = new IdentityHashMap<>();
        Map<AnimationClip, VisualSprite> clipSprites = new IdentityHashMap<>();

        try {
            for (VisualType type : definition.getTypes(VisualType.KIND).getTypes()) {
                TypeDefinition<VisualType> visual = definition.getDefinition(type);
                String sheetName = visual.get(VisualProperties.SPRITE_SHEET);
                Integer facings = visual.get(VisualProperties.FACINGS);
                AnimationSet set = visual.get(VisualProperties.ANIMATION_SET);
                AnimationClip idle = set != null ? set.findClip(AnimationKind.IDLE) : null;
                ResourceKey sheetKey = VisualProperties.getSpriteSheetKey(type, sheetName != null ? sheetName : "");
                VisualSprite sheetSprite = openSprite(resources, pool, selector, options, tracked, sheetKey, facings != null ? facings : 1,
                                                      idle != null && idle.findSheet() == null ? idle : null);

                if (set != null) {
                    sets.put(type, set);

                    for (int animation = 0; animation < set.getAnimationCount(); animation++) {
                        AnimationClip clip = set.getClip(animation);
                        ResourceKey clipSheet = clip.findSheet();

                        if (clipSheet != null && !clipSprites.containsKey(clip)) {
                            VisualSprite clipSprite = openSprite(resources, pool, selector, options, tracked, clipSheet, clip.getFacings(), clip);

                            if (clipSprite != null) {
                                clipSprites.put(clip, clipSprite);
                            }
                        }
                    }
                }

                if (sheetSprite != null) {
                    sheetSprites.put(type, sheetSprite);
                }

                VisualSprite standingSprite = idle != null && idle.findSheet() != null ? clipSprites.get(idle) : sheetSprite;

                if (standingSprite != null) {
                    standingSprites.put(type, standingSprite);
                }
            }
        } catch (IOException | RuntimeException exception) {
            closeSheets(tracked);

            throw exception;
        }

        return new VisualSprites(definition, pool, tracked, sets, sheetSprites, standingSprites, clipSprites);
    }

    /**
     * Tracks a sheet and its detail sheets in a pool with the {@link #DEFAULT_OPTIONS}.
     *
     * @param pool   the pool
     * @param sheets the sheet with its detail sheets
     * @return the resident sheet with its resident detail sheets, at the same multiples
     * @throws IllegalArgumentException if the pool tracks one of the sheets with other options
     * @throws IllegalStateException    if the pool is closed
     */
    public static @NotNull DetailSet<ResidentSheet> trackSheets(@NotNull ResidencyPool pool, @NotNull DetailSet<SpriteSheet> sheets) {
        return trackSheets(pool, sheets, DEFAULT_OPTIONS);
    }

    /**
     * Tracks a sheet and its detail sheets in a pool. If one of them fails, the pool entries this call added are closed; the entries the pool
     * had before stay.
     *
     * @param pool    the pool
     * @param sheets  the sheet with its detail sheets
     * @param options how the sheets become textures
     * @return the resident sheet with its resident detail sheets, at the same multiples
     * @throws IllegalArgumentException if the pool tracks one of the sheets with other options
     * @throws IllegalStateException    if the pool is closed
     */
    public static @NotNull DetailSet<ResidentSheet> trackSheets(@NotNull ResidencyPool pool, @NotNull DetailSet<SpriteSheet> sheets,
                                                                @NotNull SheetTextureOptions options) {
        List<ResidentSheet> added = new ArrayList<>();
        List<ResidentSheet> details = new ArrayList<>();
        int[] multiples = new int[sheets.getDetailCount()];

        try {
            for (int index = 0; index < multiples.length; index++) {
                details.add(trackSheet(pool, sheets.getDetail(index), options, added));
                multiples[index] = sheets.getMultiple(index);
            }

            return new DetailSet<>(trackSheet(pool, sheets.getResource(), options, added), details, multiples);
        } catch (RuntimeException exception) {
            for (ResidentSheet entry : added) {
                IgnoreException.execute(
                        entry::close
                );
            }

            throw exception;
        }
    }

    /**
     * Tracks one sheet in a pool and lists its entry if the pool did not have it before.
     */
    private static @NotNull ResidentSheet trackSheet(@NotNull ResidencyPool pool, @NotNull SpriteSheet sheet, @NotNull SheetTextureOptions options,
                                                     @NotNull List<@NotNull ResidentSheet> added) {
        int entryCount = pool.getEntries().size();
        ResidentSheet entry = pool.trackSheet(sheet, options);

        if (pool.getEntries().size() > entryCount) {
            added.add(entry);
        }

        return entry;
    }

    /**
     * Opens the sprite of one sheet with the standing frame of a clip, tracking the sheet once; {@code null} if the resources have no such sheet.
     */
    private static @Nullable VisualSprite openSprite(@NotNull ResourceProvider resources, @NotNull ResidencyPool pool,
                                                     @NotNull MaterialSelector selector, @NotNull SheetTextureOptions options,
                                                     @NotNull Map<@NotNull ResourceKey, @NotNull DetailSet<ResidentSheet>> tracked,
                                                     @NotNull ResourceKey key, int facings, @Nullable AnimationClip clip) throws IOException {
        DetailSet<ResidentSheet> sheets = tracked.get(key);

        if (sheets == null) {
            try {
                sheets = trackSheets(pool, DetailUtils.loadSpriteSheets(resources, key), options);
            } catch (ResourceNotFoundException exception) {
                return null;
            }

            tracked.put(key, sheets);
        }

        SpriteSheet sheet = sheets.getResource().findSheet();

        if (sheet == null) {
            throw Exceptions.newIllegalStateException("The sprite sheet {0} is not loaded.", key);
        }

        int columns = sheet.getLayout().getFrameCount() / Math.max(facings, 1);
        int standingFrame = findStandingFrame(clip);

        return new VisualSprite(sheets, selector.select(sheet), facings, standingFrame < columns ? standingFrame : 0);
    }

    private static int findStandingFrame(@Nullable AnimationClip clip) {
        if (clip == null) {
            return 0;
        }

        AnimationProgram program = clip.getProgram();
        int position = clip.getStartPosition();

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

    /**
     * Closes the pool entries of tracked sheets and their detail sheets and forgets them.
     */
    private static void closeSheets(@NotNull Map<@NotNull ResourceKey, @NotNull DetailSet<ResidentSheet>> tracked) {
        for (DetailSet<ResidentSheet> sheets : tracked.values()) {
            IgnoreException.execute(
                    sheets.getResource()::close
            );

            for (int index = 0; index < sheets.getDetailCount(); index++) {
                IgnoreException.execute(
                        sheets.getDetail(index)::close
                );
            }
        }

        tracked.clear();
    }


    private final @NotNull ContentDefinition definition;
    private final @NotNull ResidencyPool pool;
    private final @NotNull Map<@NotNull ResourceKey, @NotNull DetailSet<ResidentSheet>> tracked;

    private final @NotNull Map<@NotNull VisualType, @NotNull AnimationSet> sets;
    private final @NotNull Map<@NotNull VisualType, @NotNull VisualSprite> sheetSprites;
    private final @NotNull Map<@NotNull VisualType, @NotNull VisualSprite> standingSprites;
    private final @NotNull Map<@NotNull AnimationClip, @NotNull VisualSprite> clipSprites;

    private VisualSprites(@NotNull ContentDefinition definition, @NotNull ResidencyPool pool,
                          @NotNull Map<@NotNull ResourceKey, @NotNull DetailSet<ResidentSheet>> tracked,
                          @NotNull Map<@NotNull VisualType, @NotNull AnimationSet> sets,
                          @NotNull Map<@NotNull VisualType, @NotNull VisualSprite> sheetSprites,
                          @NotNull Map<@NotNull VisualType, @NotNull VisualSprite> standingSprites,
                          @NotNull Map<@NotNull AnimationClip, @NotNull VisualSprite> clipSprites) {
        this.definition = definition;
        this.pool       = pool;
        this.tracked    = tracked;

        this.sets            = sets;
        this.sheetSprites    = sheetSprites;
        this.standingSprites = standingSprites;
        this.clipSprites     = clipSprites;
    }

    /**
     * @return the pool the sheets are tracked in
     */
    public @NotNull ResidencyPool getPool() {
        return this.pool;
    }

    /**
     * Finds the sprite a visual type shows when it stands: the sprite of its {@link AnimationKind#IDLE} clip if that clip has its own sheet,
     * else the sprite of the visual's sheet.
     *
     * @param type the visual type
     * @return the sprite, or {@code null} for a type without such a sheet
     */
    public @Nullable VisualSprite findSprite(@NotNull VisualType type) {
        return this.standingSprites.get(type);
    }

    /**
     * Finds the sprite a visual type shows while it plays an animation: the sprite of the kind's clip if that clip has its own sheet, the sprite
     * of the visual's sheet for a clip without, and the standing sprite ({@link #findSprite(VisualType)}) for a kind the visual's set lacks.
     *
     * @param type the visual type
     * @param kind the animation kind the entity plays, or {@code null} for none
     * @return the sprite, or {@code null} for a type without such a sheet
     */
    public @Nullable VisualSprite findSprite(@NotNull VisualType type, @Nullable AnimationKind kind) {
        AnimationSet set = this.sets.get(type);
        AnimationClip clip = set != null && kind != null ? set.findClip(kind) : null;

        if (clip == null) {
            return this.standingSprites.get(type);
        }

        return clip.findSheet() != null ? this.clipSprites.get(clip) : this.sheetSprites.get(type);
    }

    /**
     * Finds the standing sprite of the visual a unit type names ({@link UnitProperties#VISUAL}, {@link #findSprite(VisualType)}).
     *
     * @param type the unit type
     * @return the sprite, or {@code null} for a type without visual or a visual without a sheet
     */
    public @Nullable VisualSprite findUnitSprite(@NotNull UnitType type) {
        VisualType visual = this.definition.getDefinition(type).get(UnitProperties.VISUAL);

        return visual != null ? this.standingSprites.get(visual) : null;
    }

    /**
     * Disposes resources: closes the pool entries of the sheets and their detail sheets, which releases their textures, and forgets the sprites.
     * Closing again does nothing.
     */
    @Override
    public void close() {
        closeSheets(this.tracked);

        this.sets.clear();
        this.sheetSprites.clear();
        this.standingSprites.clear();
        this.clipSprites.clear();
    }
}
