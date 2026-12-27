package org.fogofwarlabs.sc4j.example.content;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.pack.PackContent;
import org.fogofwarlabs.sc4j.engine.pack.PackContentReader;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirements;
import org.fogofwarlabs.sc4j.example.order.ExampleOrders;
import org.jetbrains.annotations.NotNull;

import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the content of the example: its pack in the engine standard data pack format, read from the example's own class loader, the types of
 * the pack's content definitions, the order types among them, and the schema the pack was read with. The two factions, North and South, have
 * the same worker, hall, house, barracks and soldier; the ranged unit differs. Both gather ore from neutral ore fields and use food as their
 * capacity.
 */
public final class ExampleContent implements Closeable {
    /**
     * The resource path of the example's pack root.
     */
    public static final @NotNull String PACK_ROOT = "example/pack";

    /**
     * The name of the only resource kind in the pack's namespace.
     */
    public static final @NotNull String ORE = "ore";

    /**
     * Opens the example's pack in the resources of a class loader and reads its content.
     *
     * @param loader the class loader of the example's classes and resources
     * @return the created {@link ExampleContent} instance, closed by the caller
     * @throws IOException if the pack or its content cannot be read
     */
    public static @NotNull ExampleContent open(@NotNull ClassLoader loader) throws IOException {
        PackAssets pack = PackAssets.openResources(loader, PACK_ROOT);

        try {
            ContentRegistry schema = new ContentRegistry();
            PackContent content = PackContentReader.read(pack, schema);

            content.register(schema);

            return new ExampleContent(pack, new ExampleOrders(schema, content.getNamespace()), content, schema);
        } catch (IOException | RuntimeException exception) {
            IgnoreException.execute(
                    pack::close
            );

            throw exception;
        }
    }


    private final @NotNull PackAssets pack;

    private final @NotNull ExampleOrders orders;
    private final @NotNull PackContent content;
    private final @NotNull ContentSchema schema;

    private final @NotNull ResourceKind ore;

    private ExampleContent(@NotNull PackAssets pack, @NotNull ExampleOrders orders, @NotNull PackContent content, @NotNull ContentSchema schema) {
        this.pack = pack;

        this.orders  = orders;
        this.content = content;
        this.schema  = schema;

        this.ore = content.require(ResourceKind.KIND, ContentId.of(content.getNamespace(), ORE));
    }

    /**
     * @return the example's pack, the provider of its resources
     */
    public @NotNull PackAssets getPack() {
        return this.pack;
    }

    /**
     * @return the order types and the command stream of the example
     */
    public @NotNull ExampleOrders getOrders() {
        return this.orders;
    }

    /**
     * @return the declarative requirements of the pack content
     */
    public @NotNull DeclarativeRequirements getRequirements() {
        return this.content.getRequirements();
    }

    /**
     * @return the engine content schema with the pack's types registered, which the example's maps are read with before a game definition exists
     */
    public @NotNull ContentSchema getSchema() {
        return this.schema;
    }

    /**
     * @return the ore, the only resource kind
     */
    public @NotNull ResourceKind getOre() {
        return this.ore;
    }

    /**
     * @return the factions in content order, the factions a game setup may name
     */
    public @NotNull List<@NotNull Faction> getFactions() {
        return this.content.getTypes(Faction.KIND);
    }

    /**
     * @return the unit types in content order
     */
    public @NotNull List<@NotNull UnitType> getUnitTypes() {
        return this.content.getTypes(UnitType.KIND);
    }


    /**
     * Returns the types the default client shows by name: the factions, the unit types, the resource and the capacity kinds.
     *
     * @return the types in content order
     */
    public @NotNull List<@NotNull ContentType> getShownTypes() {
        List<ContentType> types = new ArrayList<>(this.content.getTypes(Faction.KIND));

        types.addAll(this.content.getTypes(UnitType.KIND));
        types.addAll(this.content.getTypes(ResourceKind.KIND));
        types.addAll(this.content.getTypes(CapacityKind.KIND));

        return types;
    }

    /**
     * Creates the codec of the example's game setups, which network games and replays use: the factions in content order, no options. Every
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
     * @param name the name in the pack's namespace, such as {@code "north-worker"}
     * @return the unit type
     * @throws IllegalArgumentException if the content has no unit type of the name
     */
    public @NotNull UnitType requireUnitType(@NotNull String name) {
        return this.content.require(UnitType.KIND, ContentId.of(this.content.getNamespace(), name));
    }

    /**
     * Registers the pack's types with their definitions, the order types among them, in the content of the example's games.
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
