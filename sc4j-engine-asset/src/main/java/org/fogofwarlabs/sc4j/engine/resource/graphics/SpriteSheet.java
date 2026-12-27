package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the frames of one animated picture: its geometry ({@link SpriteLayout}) and its layers ({@link SheetLayer}), each a role with its
 * texels. Every layer covers the whole atlas, at a resolution of its own with the atlas's aspect ratio, so every layer samples a frame by
 * the same atlas rectangle. A sheet needs no colour layer; what a drawing needs is up to the drawing.
 * <p>
 * Palette indices ({@link PixelFormat#INDEXED_8}) are stored only for roles of {@link RoleKind#COLOR}. A sheet never changes; it holds heap
 * texels only where its loader chose resident bytes, so a sheet is cheap to keep and serves as a key.
 */
public final class SpriteSheet {
    private final @NotNull SpriteLayout layout;
    private final @NotNull List<@NotNull SheetLayer> layers;

    /**
     * Creates a {@link SpriteSheet} instance.
     *
     * @param layout the geometry
     * @param layers the layers, at least one, each role once, copied
     * @throws IllegalArgumentException if there is no layer, a role is given twice, a layer has another aspect ratio than the atlas or a role not of {@link RoleKind#COLOR} stores palette indices
     */
    public SpriteSheet(@NotNull SpriteLayout layout, @NotNull List<@NotNull SheetLayer> layers) {
        if (layers.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("A sprite sheet has at least one layer.");
        }

        for (int index = 0; index < layers.size(); index++) {
            SheetLayer layer = layers.get(index);
            LayerStorage storage = layer.getStorage();

            for (int previous = 0; previous < index; previous++) {
                if (layers.get(previous).getRole() == layer.getRole()) {
                    throw Exceptions.newIllegalArgumentException("The role {0} is given twice.", layer.getRole());
                }
            }

            if ((long) storage.getWidth() * layout.getAtlasHeight() != (long) storage.getHeight() * layout.getAtlasWidth()) {
                throw Exceptions.newIllegalArgumentException("The {0} layer of {1}x{2} texels has another aspect ratio than the {3}x{4} atlas.",
                                                             layer.getRole(), storage.getWidth(), storage.getHeight(),
                                                             layout.getAtlasWidth(), layout.getAtlasHeight());
            }

            if (storage instanceof PixelStorage pixels && pixels.getPixelFormat() == PixelFormat.INDEXED_8 &&
                layer.getRole().getKind() != RoleKind.COLOR) {
                throw Exceptions.newIllegalArgumentException("The {0} layer stores palette indices; only colour roles do.", layer.getRole());
            }
        }

        this.layout = layout;
        this.layers = List.copyOf(layers);
    }

    /**
     * @return the geometry
     */
    public @NotNull SpriteLayout getLayout() {
        return this.layout;
    }

    /**
     * @return the layers in order, unmodifiable
     */
    public @NotNull List<@NotNull SheetLayer> getLayers() {
        return this.layers;
    }


    /**
     * Finds the layer of a role.
     *
     * @param role the role
     * @return the layer, or {@code null} if the sheet has no layer of the role
     */
    public @Nullable SheetLayer findLayer(@NotNull LayerRole role) {
        for (SheetLayer layer : this.layers) {
            if (layer.getRole() == role) {
                return layer;
            }
        }

        return null;
    }

    /**
     * Returns the layer of a role.
     *
     * @param role the role
     * @return the layer
     * @throws IllegalArgumentException if the sheet has no layer of the role
     */
    public @NotNull SheetLayer getLayer(@NotNull LayerRole role) {
        SheetLayer layer = this.findLayer(role);

        if (layer == null) {
            throw Exceptions.newIllegalArgumentException("The sprite sheet has no {0} layer.", role);
        }

        return layer;
    }

    /**
     * Checks whether the sheet has a layer of a role.
     *
     * @param role the role
     * @return {@code true} if the sheet has a layer of the role, {@code false} otherwise
     */
    public boolean hasLayer(@NotNull LayerRole role) {
        return this.findLayer(role) != null;
    }

    /**
     * Returns how many texels of a layer make one projected pixel at zoom {@code 1}: the layer's texels per layout unit times the layout's
     * units per pixel.
     *
     * @param role the role of the layer
     * @return the texels per pixel
     * @throws IllegalArgumentException if the sheet has no layer of the role
     */
    public double getTexelsPerPixel(@NotNull LayerRole role) {
        return (double) this.getLayer(role).getStorage().getWidth() / this.layout.getAtlasWidth() * this.layout.getUnitsPerPixel();
    }

    /**
     * @return the number of stored bytes of all layers and levels
     */
    public long getByteSize() {
        long size = 0;

        for (SheetLayer layer : this.layers) {
            size += layer.getStorage().getByteSize();
        }

        return size;
    }

    /**
     * Creates a sheet with a layer added, or with the layer of the same role replaced.
     *
     * @param layer the layer
     * @return the created sheet, with the same layout
     * @throws IllegalArgumentException if the layer has another aspect ratio than the atlas or stores palette indices for a role not of {@link RoleKind#COLOR}
     */
    public @NotNull SpriteSheet withLayer(@NotNull SheetLayer layer) {
        List<SheetLayer> result = new ArrayList<>(this.layers.size() + 1);
        boolean replaced = false;

        for (SheetLayer existing : this.layers) {
            if (existing.getRole() == layer.getRole()) {
                result.add(layer);

                replaced = true;
            } else {
                result.add(existing);
            }
        }

        if (!replaced) {
            result.add(layer);
        }

        return new SpriteSheet(this.layout, result);
    }
}
