package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.definition.FactionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * Carries what the strategies of one computer player read and act through: the game, the player, the settings, the player actions (the one
 * validated way to act, as for a player's commands) with the player's request, the systems the strategies read, the unit types of the player's
 * faction, and what the player knows. The request names no command ({@link ActionRequest#of}), so a game's rules tell a computer player's action
 * from a command; an order the strategy chooses for its own unit outside the rules of the commands takes the trusted path
 * ({@link PlayerActions#assignOrder}). The controller creates one per computer player and refreshes it before every decision ({@link #refresh}):
 * the count of the player's units per type and the base.
 * <p>
 * The faction of the player's setup slot names the worker, the town hall and the capacity provider ({@link FactionProperties}); every other
 * structure type ({@link UnitTag#STRUCTURE}) of the faction is a production building, and every other unit type of the faction with a weapon
 * mount a fighting unit. The base is the first completed town hall of the player in pool order. The player knows the units it sees
 * ({@link VisibilitySystem#isUnitVisible}), or every unit with {@link ComputerSettings#isOmniscient()}.
 * <p>
 * Determinism contract: the context visits units in pool order, draws no random value and allocates nothing after it is created.
 */
public final class ComputerContext {
    private final @NotNull Game game;
    private final @NotNull Player player;
    private final @NotNull ComputerSettings settings;

    private final @NotNull ActionRequest request;
    private final @NotNull PlayerActions actions;

    private final @NotNull OrderSystem orders;
    private final @NotNull ProductionSystem production;
    private final @NotNull ConstructionSystem construction;
    private final @NotNull EconomySystem economy;
    private final @NotNull HarvestSystem harvest;
    private final @NotNull VisibilitySystem visibility;

    private final @Nullable Faction faction;
    private final @Nullable UnitType worker;
    private final @Nullable UnitType townHall;
    private final @Nullable UnitType capacityProvider;
    private final @NotNull List<@NotNull UnitType> productionTypes;
    private final @NotNull List<@NotNull UnitType> fightingTypes;

    private final @NotNull List<@NotNull CapacityKind> capacityKinds;
    private final @NotNull TypeTable<UnitType> unitTypes;

    private final int @NotNull [] counts;
    private @Nullable Unit base;

    private final @NotNull MutableOrderTarget scratchTarget;

    /**
     * Creates a {@link ComputerContext} instance for a player of a game whose systems exist; it reads the faction of the player's setup slot and
     * sorts the unit types of that faction.
     *
     * @param game     the game
     * @param player   the player
     * @param settings the settings of the computer player
     * @throws IllegalArgumentException if the player is not a player of the game
     * @throws IllegalStateException    if the game has no harvest system
     */
    public ComputerContext(@NotNull Game game, @NotNull Player player, @NotNull ComputerSettings settings) {
        PlayerSlot slot = game.findSlot(player);
        Faction slotFaction = slot != null ? slot.getFaction() : null;
        TypeDefinition<Faction> definition = slotFaction != null ? game.getContent().getDefinition().getDefinition(slotFaction) : null;
        List<UnitType> types = game.getContent().getDefinition().getTypes(UnitType.KIND).getTypes();
        TypeTable<UnitType> table = game.getContent().getTable(UnitType.KIND);
        UnitType ownWorker = definition != null ? definition.get(FactionProperties.WORKER) : null;
        UnitType ownTownHall = definition != null ? definition.get(FactionProperties.TOWN_HALL) : null;
        UnitType ownProvider = definition != null ? definition.get(FactionProperties.CAPACITY_PROVIDER) : null;

        this.game     = game;
        this.player   = player;
        this.settings = settings;

        this.request = game.getPlayerActions().getRequest(player);
        this.actions = game.getPlayerActions();

        this.orders       = game.getSystem(OrderSystem.KEY);
        this.production   = game.getSystem(ProductionSystem.KEY);
        this.construction = game.getSystem(ConstructionSystem.KEY);
        this.economy      = game.getSystem(EconomySystem.KEY);
        this.harvest      = game.getSystem(HarvestSystem.KEY);
        this.visibility   = game.getSystem(VisibilitySystem.KEY);

        this.faction          = slotFaction;
        this.worker           = ownWorker;
        this.townHall         = ownTownHall;
        this.capacityProvider = ownProvider;
        this.productionTypes  = types.stream()
                                     .filter(type -> table.get(UnitProperties.FACTION, type) == slotFaction &&
                                                     table.has(UnitProperties.TAGS, type, UnitTag.STRUCTURE) &&
                                                     type != ownTownHall && type != ownProvider)
                                     .toList();
        this.fightingTypes    = types.stream()
                                     .filter(type -> table.get(UnitProperties.FACTION, type) == slotFaction &&
                                                     !table.has(UnitProperties.TAGS, type, UnitTag.STRUCTURE) && type != ownWorker &&
                                                     !table.get(UnitProperties.WEAPONS, type).isEmpty())
                                     .toList();

        this.capacityKinds = game.getContent().getDefinition().getTypes(CapacityKind.KIND).getTypes();
        this.unitTypes     = table;

        this.counts = new int[types.size()];
        this.base   = null;

        this.scratchTarget = new MutableOrderTarget();
    }

    /**
     * @return the game
     */
    public @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the player the computer plays
     */
    public @NotNull Player getPlayer() {
        return this.player;
    }

    /**
     * @return the settings of the computer player
     */
    public @NotNull ComputerSettings getSettings() {
        return this.settings;
    }

    /**
     * @return the request the strategies act with: the player's, without command; its preview ({@link ActionRequest#getPreview()}) only checks
     */
    public @NotNull ActionRequest getRequest() {
        return this.request;
    }

    /**
     * @return the player actions of the game, through which the strategies act
     */
    public @NotNull PlayerActions getActions() {
        return this.actions;
    }

    /**
     * @return the order system of the game, which tells what a unit does
     */
    public @NotNull OrderSystem getOrders() {
        return this.orders;
    }

    /**
     * @return the production system of the game, which tells what a producer trains
     */
    public @NotNull ProductionSystem getProduction() {
        return this.production;
    }

    /**
     * @return the construction system of the game, which tells what a worker builds and where a building may stand
     */
    public @NotNull ConstructionSystem getConstruction() {
        return this.construction;
    }

    /**
     * @return the economy system of the game, which tells the player's resources and capacity
     */
    public @NotNull EconomySystem getEconomy() {
        return this.economy;
    }

    /**
     * @return the harvest system of the game, which finds resource containers
     */
    public @NotNull HarvestSystem getHarvest() {
        return this.harvest;
    }

    /**
     * @return the visibility system of the game, which tells what the player sees and has explored
     */
    public @NotNull VisibilitySystem getVisibility() {
        return this.visibility;
    }

    /**
     * @return the faction of the player's setup slot, or {@code null} for a slot without faction
     */
    public @Nullable Faction getFaction() {
        return this.faction;
    }

    /**
     * @return the worker type of the faction, or {@code null} if it names none
     */
    public @Nullable UnitType getWorkerType() {
        return this.worker;
    }

    /**
     * @return the town hall type of the faction, or {@code null} if it names none
     */
    public @Nullable UnitType getTownHallType() {
        return this.townHall;
    }

    /**
     * @return the capacity provider type of the faction, or {@code null} if it names none
     */
    public @Nullable UnitType getCapacityProviderType() {
        return this.capacityProvider;
    }

    /**
     * @return the production building types of the faction in content order, unmodifiable
     */
    public @NotNull List<@NotNull UnitType> getProductionTypes() {
        return this.productionTypes;
    }

    /**
     * @return the fighting unit types of the faction in content order, unmodifiable
     */
    public @NotNull List<@NotNull UnitType> getFightingTypes() {
        return this.fightingTypes;
    }

    /**
     * @return the capacity kinds of the content in content order
     */
    public @NotNull List<@NotNull CapacityKind> getCapacityKinds() {
        return this.capacityKinds;
    }

    /**
     * @return the unit type table of the game
     */
    public @NotNull TypeTable<UnitType> getUnitTypes() {
        return this.unitTypes;
    }

    /**
     * @return the base of the current decision: the first completed town hall of the player in pool order, or {@code null} without one
     */
    public @Nullable Unit getBase() {
        return this.base;
    }

    /**
     * Returns how many units of a type the player has in the current decision, counting buildings under construction, buildings a worker is
     * ordered to build and the units the strategies ordered in this decision.
     *
     * @param type the unit type
     * @return the count
     */
    public int getCount(@NotNull UnitType type) {
        return this.counts[this.unitTypes.indexOf(type)];
    }

    /**
     * @return a target the strategies fill for an order they give; the order system copies it, so it serves every order without allocating
     */
    public @NotNull MutableOrderTarget getScratchTarget() {
        return this.scratchTarget;
    }


    /**
     * Counts the player's units by type and finds the base, for a new decision; the controller calls it before its strategies. Buildings under
     * construction and buildings a worker is ordered to build count as well.
     */
    public void refresh() {
        EntityPool<Unit> units = this.game.getPool(Unit.KIND);
        Unit found = null;

        Arrays.fill(this.counts, 0);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            UnitType type = unit.getType();

            if (unit.getOwner() != this.player || type == null) {
                continue;
            }

            this.counts[this.unitTypes.indexOf(type)]++;

            UnitType planned = this.construction.getConstructionType(unit);

            if (planned != null && this.construction.getConstructedBuilding(unit) == null) {
                this.counts[this.unitTypes.indexOf(planned)]++;
            }

            if (found == null && type == this.townHall && unit.isComplete()) {
                found = unit;
            }
        }

        this.base = found;
    }

    /**
     * Counts one more unit of a type for the rest of the decision, after a strategy ordered it.
     *
     * @param type the unit type
     */
    public void addCount(@NotNull UnitType type) {
        this.counts[this.unitTypes.indexOf(type)]++;
    }

    /**
     * Checks whether a unit idles: its order is none or the idle order of its type ({@link UnitProperties#IDLE_ORDER}).
     *
     * @param unit the unit
     * @return {@code true} if the unit has a type and idles, {@code false} otherwise
     */
    public boolean isIdle(@NotNull Unit unit) {
        UnitType type = unit.getType();
        OrderType order = this.orders.getOrderType(unit);

        return type != null && (order == null || order == this.unitTypes.get(UnitProperties.IDLE_ORDER, type));
    }

    /**
     * Checks whether a unit is of a fighting unit type of the player's faction.
     *
     * @param unit the unit
     * @return {@code true} if the unit's type is a fighting unit type of the faction, {@code false} otherwise
     */
    public boolean isFighter(@NotNull Unit unit) {
        UnitType type = unit.getType();

        return type != null && this.fightingTypes.contains(type);
    }

    /**
     * Checks whether the player knows a unit: it sees it ({@link VisibilitySystem#isUnitVisible}), or the computer player is omniscient
     * ({@link ComputerSettings#isOmniscient()}).
     *
     * @param unit the unit
     * @return {@code true} if the player knows the unit, {@code false} otherwise
     */
    public boolean isKnown(@NotNull Unit unit) {
        return this.settings.isOmniscient() || this.visibility.isUnitVisible(this.player, unit);
    }

    /**
     * Checks whether a producer of the player may train a unit type now and the entry would start without waiting for capacity
     * ({@link PlayerActions#checkTraining}, {@link ProductionSystem#checkWaiting}).
     *
     * @param type     the unit type
     * @param producer the producing unit
     * @return {@code true} if the producer may train the type now without waiting, {@code false} otherwise
     */
    public boolean canTrain(@NotNull UnitType type, @NotNull Unit producer) {
        return this.actions.checkTraining(this.request, producer, type).isAllowed() && this.production.checkWaiting(producer, type).isAllowed();
    }
}
