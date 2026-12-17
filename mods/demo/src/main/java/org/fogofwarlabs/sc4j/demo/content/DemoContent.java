package org.fogofwarlabs.sc4j.demo.content;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.demo.order.DemoOrders;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.pack.PackContent;
import org.fogofwarlabs.sc4j.engine.pack.PackContentReader;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirements;
import org.jetbrains.annotations.NotNull;

import java.io.Closeable;
import java.io.IOException;
import java.util.List;

/**
 * Holds the content of the demo: its pack in the engine standard data pack format, read from the demo's own class loader, the types and the
 * animation library of the pack's content definitions, the order types among them, and the schema the pack was read with. The two factions are
 * Dawnhold, the valley folk, and Cindermaw, the hill clans; each has a worker, a town hall, a supply building, a production building, a melee
 * and a ranged unit, and both mine gold from neutral gold mines.
 */
public final class DemoContent implements Closeable {
    /**
     * The resource path of the demo's pack root.
     */
    public static final @NotNull String PACK_ROOT = "demo/pack";

    /**
     * The name of the valley folk faction in the pack's namespace.
     */
    public static final @NotNull String DAWNHOLD = "dawnhold";
    /**
     * The name of the hill clans faction in the pack's namespace.
     */
    public static final @NotNull String CINDERMAW = "cindermaw";

    /**
     * The name of the only resource kind in the pack's namespace.
     */
    public static final @NotNull String GOLD = "gold";
    /**
     * The name of the only capacity kind in the pack's namespace.
     */
    public static final @NotNull String SUPPLY = "supply";

    /**
     * Opens the demo's pack in the resources of a class loader and reads its content.
     *
     * @param loader the class loader of the demo's classes and resources
     * @return the created {@link DemoContent} instance, closed by the caller
     * @throws IOException if the pack or its content cannot be read
     */
    public static @NotNull DemoContent open(@NotNull ClassLoader loader) throws IOException {
        PackAssets pack = PackAssets.openResources(loader, PACK_ROOT);

        try {
            ContentRegistry schema = new ContentRegistry();
            PackContent content = PackContentReader.read(pack, schema);

            content.register(schema);

            return new DemoContent(pack, new DemoOrders(schema, content.getNamespace()), content, schema);
        } catch (IOException | RuntimeException exception) {
            IgnoreException.execute(
                    pack::close
            );

            throw exception;
        }
    }


    private final @NotNull PackAssets pack;

    private final @NotNull DemoOrders orders;
    private final @NotNull PackContent content;
    private final @NotNull ContentSchema schema;

    private final @NotNull Faction dawnhold;
    private final @NotNull Faction cindermaw;

    private final @NotNull ResourceKind gold;
    private final @NotNull CapacityKind supply;

    private DemoContent(@NotNull PackAssets pack, @NotNull DemoOrders orders, @NotNull PackContent content, @NotNull ContentSchema schema) {
        this.pack = pack;

        this.orders  = orders;
        this.content = content;
        this.schema  = schema;

        this.dawnhold  = content.require(Faction.KIND, ContentId.of(content.getNamespace(), DAWNHOLD));
        this.cindermaw = content.require(Faction.KIND, ContentId.of(content.getNamespace(), CINDERMAW));

        this.gold   = content.require(ResourceKind.KIND, ContentId.of(content.getNamespace(), GOLD));
        this.supply = content.require(CapacityKind.KIND, ContentId.of(content.getNamespace(), SUPPLY));
    }

    /**
     * @return the demo's pack, the provider of its resources
     */
    public @NotNull PackAssets getPack() {
        return this.pack;
    }

    /**
     * @return the order types and the command stream of the demo
     */
    public @NotNull DemoOrders getOrders() {
        return this.orders;
    }

    /**
     * @return the declarative requirements of the pack content
     */
    public @NotNull DeclarativeRequirements getRequirements() {
        return this.content.getRequirements();
    }

    /**
     * @return the engine content schema with the pack's types registered, which the demo's maps are read with before a game definition exists
     */
    public @NotNull ContentSchema getSchema() {
        return this.schema;
    }

    /**
     * @return the valley folk faction
     */
    public @NotNull Faction getDawnhold() {
        return this.dawnhold;
    }

    /**
     * @return the hill clans faction
     */
    public @NotNull Faction getCindermaw() {
        return this.cindermaw;
    }

    /**
     * @return the gold resource kind
     */
    public @NotNull ResourceKind getGold() {
        return this.gold;
    }

    /**
     * @return the supply, the only capacity kind: the units of a player use it and the town halls and supply buildings provide it
     */
    public @NotNull CapacityKind getSupply() {
        return this.supply;
    }

    /**
     * @return the factions in content order, the factions a game setup may name
     */
    public @NotNull List<@NotNull Faction> getFactions() {
        return this.content.getTypes(Faction.KIND);
    }

    /**
     * @return the unit types in content order, the types a map names by their content ids
     */
    public @NotNull List<@NotNull UnitType> getUnitTypes() {
        return this.content.getTypes(UnitType.KIND);
    }

    /**
     * @return the resource kinds in content order
     */
    public @NotNull List<@NotNull ResourceKind> getResourceKinds() {
        return this.content.getTypes(ResourceKind.KIND);
    }


    /**
     * Creates the codec of the demo's game setups, which network games and replays use: the factions in content order, no options. Every
     * machine builds the same codec.
     *
     * @return the created {@link GameSetupCodec} instance
     */
    public @NotNull GameSetupCodec createSetupCodec() {
        return new GameSetupCodec(this.getFactions(), List.of());
    }

    /**
     * Returns a unit type of the content.
     *
     * @param name the name in the pack's namespace, such as {@code "tiller"}
     * @return the unit type
     * @throws IllegalArgumentException if the content has no unit type of the name
     */
    public @NotNull UnitType requireUnitType(@NotNull String name) {
        return this.content.require(UnitType.KIND, ContentId.of(this.content.getNamespace(), name));
    }

    /**
     * Registers the pack's types with their definitions, the order types among them, and its animation library in the content of the demo's
     * games.
     *
     * @param registry the content registry
     */
    public void register(@NotNull ContentRegistry registry) {
        this.content.register(registry);
    }

    /**
     * Closes the pack.
     *
     * @throws IOException if the pack cannot be closed
     */
    @Override
    public void close() throws IOException {
        this.pack.close();
    }
}
