package org.fogofwarlabs.sc4j.engine.client.render.residency;

import org.fogofwarlabs.sc4j.engine.client.render.SampledTexture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureLayout;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSpec;
import org.fogofwarlabs.sc4j.engine.client.render.upload.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;
import java.util.function.Function;

/**
 * Holds one sprite sheet that a {@link ResidencyPool} tracks ({@link ResidencyPool#trackSheet}): its textures by role, uploaded role by role
 * as they are acquired or requested, so a texture is never uploaded twice. The sheet is loaded by its {@link SheetSource} at the first upload,
 * on a preparation thread; until then {@link #findSheet()} and {@link #findLayout()} give nothing.
 * <p>
 * An acquire gives the textures when every asked role the sheet has a layer of is resident; a role the sheet has no layer of does not hold it
 * back. Missing roles are uploaded in one more preparation.
 */
public final class ResidentSheet extends ResidentEntry {
    /**
     * Prepares the missing roles of the sheet, loading the sheet first if it is not loaded; without roles it prepares every layer of the
     * loaded sheet.
     */
    private final class Preparation implements GpuPreparation<SheetTextures> {
        private final @Nullable RoleSet roles;

        private Preparation(@Nullable RoleSet roles) {
            this.roles = roles;
        }

        /**
         * Returns the bytes the preparation expects to stage: those of the roles' levels once the sheet is loaded.
         *
         * @return the expected staged bytes, {@code 0} while the sheet is not loaded
         */
        @Override
        public long getEstimatedBytes() {
            SpriteSheet known = ResidentSheet.this.sheet;

            return known != null ? new SheetPreparation(known, this.findRoles(known), ResidentSheet.this.options).getEstimatedBytes() : 0;
        }

        /**
         * Prepares the data on a background thread: loads the sheet if it is not loaded, then reads the roles' layers in the same context.
         *
         * @param context the context of the preparation: its reads, staging memory and the device's layouts
         * @return the prepared upload
         * @throws IOException if the sheet or a layer cannot be read
         */
        @Override
        public @NotNull GpuPrepared<SheetTextures> prepare(@NotNull PrepareContext context) throws IOException {
            SpriteSheet loaded = ResidentSheet.this.sheet;

            if (loaded == null) {
                loaded = ResidentSheet.this.source.loadSheet(context);

                ResidentSheet.this.publishSheet(loaded, context::createLayout);
            }

            return new SheetPreparation(loaded, this.findRoles(loaded), ResidentSheet.this.options).prepare(context);
        }

        private @NotNull RoleSet findRoles(@NotNull SpriteSheet loaded) {
            return this.roles != null ? this.roles : getRoles(loaded);
        }
    }

    private static @NotNull RoleSet getRoles(@NotNull SpriteSheet sheet) {
        List<SheetLayer> layers = sheet.getLayers();
        LayerRole[] roles = new LayerRole[layers.size()];

        for (int index = 0; index < roles.length; index++) {
            roles[index] = layers.get(index).getRole();
        }

        return RoleSet.of(roles);
    }


    private final @NotNull SheetSource source;
    private final @NotNull SheetTextureOptions options;

    private volatile @Nullable SpriteSheet sheet;

    private final @NotNull Set<@NotNull LayerRole> wantedRoles;
    private final @NotNull Map<@NotNull LayerRole, @NotNull SampledTexture> textures;
    private @Nullable SheetTextures view;

    /**
     * Creates a {@link ResidentSheet} instance that holds no texture yet.
     *
     * @param pool    the pool that tracks the entry
     * @param source  the source of the sheet
     * @param options the sampling and level limit of the textures
     */
    ResidentSheet(@NotNull ResidencyPool pool, @NotNull SheetSource source, @NotNull SheetTextureOptions options) {
        super(pool);

        this.source  = source;
        this.options = options;

        this.sheet = null;

        this.wantedRoles = new LinkedHashSet<>();
        this.textures    = new LinkedHashMap<>();
        this.view        = null;
    }

    /**
     * @return the source of the sheet
     */
    public @NotNull SheetSource getSource() {
        return this.source;
    }

    /**
     * @return the sampling and level limit of the textures
     */
    public @NotNull SheetTextureOptions getOptions() {
        return this.options;
    }

    /**
     * @return the sheet, or {@code null} until its source has loaded it
     */
    public @Nullable SpriteSheet findSheet() {
        return this.sheet;
    }

    /**
     * @return the geometry of the sheet, or {@code null} until its source has loaded it
     */
    public @Nullable SpriteLayout findLayout() {
        SpriteSheet known = this.sheet;

        return known != null ? known.getLayout() : null;
    }


    /**
     * Returns the textures of roles, uploading the missing ones; the pool's miss action ({@link ResidencyPool#getMissAction}) says whether the
     * call waits for the upload.
     *
     * @param roles the roles the drawing needs
     * @return the textures, owned by the pool until a role is released or the entry evicted, or {@code null} while a role is not resident or failed
     * @throws IllegalStateException if the entry or its pool is closed
     */
    public @Nullable SheetTextures acquire(@NotNull RoleSet roles) {
        return this.acquire(roles, this.getPool().getMissAction());
    }

    /**
     * Returns the textures of roles, uploading the missing ones.
     *
     * @param roles  the roles the drawing needs
     * @param action whether the call waits for the upload ({@link MissAction#WAIT}) or gives nothing until it is committed ({@link MissAction#DEFER})
     * @return the textures, owned by the pool until a role is released or the entry evicted, or {@code null} while a role is not resident or failed
     * @throws IllegalStateException if the entry or its pool is closed
     */
    public @Nullable SheetTextures acquire(@NotNull RoleSet roles, @NotNull MissAction action) {
        ResidencyPool pool = this.getPool();

        pool.touch(this);

        SheetTextures found = this.findTextures(roles);

        // A pending upload of other roles is finished first; the asked roles follow in one more upload.
        for (int attempt = 0; found == null && attempt < 2; attempt++) {
            this.wantedRoles.addAll(roles.getRoles());

            if (!pool.request(this, UploadPriority.NEEDED)) {
                return null;
            }

            pool.settle(this, action);
            found = this.findTextures(roles);

            if (action == MissAction.DEFER) {
                break;
            }
        }

        return found;
    }

    /**
     * Requests roles ahead of their use: uploads the missing ones, or raises the priority of the pending upload.
     *
     * @param roles    the roles
     * @param priority the priority of the upload
     * @throws IllegalStateException if the entry or its pool is closed
     */
    public void request(@NotNull RoleSet roles, @NotNull UploadPriority priority) {
        this.getPool().requireOpen(this);
        this.wantedRoles.addAll(roles.getRoles());
        this.getPool().request(this, priority);
    }

    /**
     * Releases the textures of roles; the roles are uploaded again at their next acquire.
     *
     * @param roles the roles
     * @throws IllegalStateException if the entry or its pool is closed
     */
    public void releaseRoles(@NotNull RoleSet roles) {
        ResidencyPool pool = this.getPool();
        long before = this.residentBytes;

        pool.requireOpen(this);
        this.wantedRoles.removeAll(roles.getRoles());

        for (LayerRole role : roles.getRoles()) {
            SampledTexture texture = this.textures.remove(role);

            if (texture != null) {
                texture.close();
            }
        }

        this.rebuildView();
        pool.onReleased(this, before);
    }

    private @Nullable SheetTextures findTextures(@NotNull RoleSet roles) {
        SpriteSheet known = this.sheet;

        if (known == null) {
            return null;
        }

        for (LayerRole role : roles.getRoles()) {
            if (known.hasLayer(role) && !this.textures.containsKey(role)) {
                return null;
            }
        }

        SheetTextures current = this.view;

        if (current == null) {
            current   = new SheetTextures(known.getLayout(), this.textures);
            this.view = current;
        }

        return current;
    }

    private void rebuildView() {
        SpriteSheet known = this.sheet;

        this.view          = known != null && !this.textures.isEmpty() ? new SheetTextures(known.getLayout(), this.textures) : null;
        this.residentBytes = this.view != null ? this.view.getDeviceBytes() : 0;
    }

    /**
     * Publishes a loaded sheet with the bytes its layers take on the device and whether the device converts one of them.
     *
     * @param loaded  the sheet
     * @param layouts lays out a texture spec as the device stores it
     */
    void publishSheet(@NotNull SpriteSheet loaded, @NotNull Function<@NotNull TextureSpec, @NotNull TextureLayout> layouts) {
        long bytes = 0;
        boolean anyConverted = false;

        for (SheetLayer layer : loaded.getLayers()) {
            try {
                TextureLayout layout = layouts.apply(this.options.createSpec(layer));

                bytes += layout.getStoredSize();
                anyConverted |= layout.isConverted();
            } catch (IllegalArgumentException exception) {
                // A layer the device cannot store fails at its upload; it adds nothing to the estimate.
            }
        }

        this.estimatedDeviceBytes = bytes;
        this.converted            = anyConverted;
        this.sheet                = loaded;
    }

    /**
     * Creates a {@link GpuPreparation} instance of the asked roles that are not resident and that the sheet has, or of the sheet itself while it
     * is not loaded. The asked roles are the roles acquired or requested on the entry, else the pool's default roles
     * ({@link ResidencyPool#findDefaultRoles}), else every role of the sheet.
     *
     * @return the created {@link GpuPreparation} instance, or {@code null} if nothing is missing
     */
    @Override
    @Nullable GpuPreparation<SheetTextures> createPreparation() {
        SpriteSheet known = this.sheet;
        RoleSet defaultRoles = this.getPool().findDefaultRoles();
        Set<LayerRole> asked;

        if (!this.wantedRoles.isEmpty()) {
            asked = this.wantedRoles;
        } else if (defaultRoles != null) {
            asked = defaultRoles.getRoles();
        } else if (known != null) {
            asked = getRoles(known).getRoles();
        } else {
            return new Preparation(null);
        }

        Set<LayerRole> missing = new LinkedHashSet<>();

        for (LayerRole role : asked) {
            if (!this.textures.containsKey(role) && (known == null || known.hasLayer(role))) {
                missing.add(role);
            }
        }

        if (known != null && missing.isEmpty()) {
            return null;
        }

        return new Preparation(RoleSet.of(missing.toArray(new LayerRole[0])));
    }

    /**
     * Takes in the committed textures of roles: the entry owns them from now on, and the textures of the drawing are rebuilt.
     *
     * @param resource the committed {@link SheetTextures} of the entry's preparation, owned by the entry from now on
     */
    @Override
    void adopt(@NotNull GpuResource resource) {
        SheetTextures added = (SheetTextures) resource;

        for (Map.Entry<LayerRole, SampledTexture> entry : added.getTextures().entrySet()) {
            SampledTexture previous = this.textures.put(entry.getKey(), entry.getValue());

            if (previous != null) {
                previous.close();
            }
        }

        this.rebuildView();
    }

    /**
     * Closes the textures; the resident bytes become {@code 0}.
     */
    @Override
    void release() {
        for (SampledTexture texture : this.textures.values()) {
            texture.close();
        }

        this.textures.clear();
        this.rebuildView();
    }

    /**
     * @return {@code true} if a texture of the sheet is resident, {@code false} otherwise
     */
    @Override
    boolean hasResources() {
        return !this.textures.isEmpty();
    }
}
