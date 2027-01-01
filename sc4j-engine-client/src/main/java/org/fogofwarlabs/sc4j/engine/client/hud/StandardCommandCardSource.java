package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.client.command.*;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Creates the command card of a selection from the game's content and rules: the engine default {@link CommandCardSource}. Offers come from the
 * game's offers, requirements and checks ({@link ProductionSystem#isOffered}, {@link OrderAction#checkOrder}). The buttons, in this order, up to
 * the card's cells:
 * <ul>
 *     <li>the mod's {@link OrderButton}s that a selected unit of the local player may take now or later and whose tags and filter it fits;</li>
 *     <li>for the first selected unit of the local player, in content order, every unit type it may construct ({@link ConstructAction}) or
 *     train ({@link TrainAction}), then every tech and upgrade it may research ({@link ResearchAction});</li>
 *     <li>a rally button ({@link #findRallyAction}) when the source has a rally command and that unit is a producer;</li>
 *     <li>a cancel button ({@link #findCancelAction}) when the source has a cancel command and the player may cancel what that unit makes
 *     ({@link CancelAction#canCancel}), in the last cell of a full card; a building under construction shows only the cancel button.</li>
 * </ul>
 * Order buttons keep their own hotkeys; the other buttons take theirs from the {@link CommandHotkeys}. A button whose hotkey an earlier button
 * uses shows without hotkey; hotkeys are compared with the modifiers of {@link StandardCommandIssuer#COMPARED_MODIFIERS} and a character as its
 * {@link Hotkey#findDefaultKey}.
 */
public class StandardCommandCardSource implements CommandCardSource {
    /**
     * Builds {@link StandardCommandCardSource} instances.
     */
    public static final class Builder {
        private final @NotNull Game game;
        private final @NotNull IssueOrderCommandType orders;
        private final @NotNull ContentNames names;

        private @Nullable CancelProductionCommandType cancellation;
        private @Nullable TrainUnitCommandType training;
        private @Nullable ConstructBuildingCommandType construction;
        private @Nullable ResearchTechCommandType techResearch;
        private @Nullable ResearchUpgradeCommandType upgradeResearch;
        private @Nullable CancelResearchCommandType researchCancellation;
        private @Nullable SetRallyPointCommandType rallying;

        private @NotNull List<@NotNull OrderButton> orderButtons;
        private @NotNull CommandHotkeys hotkeys;
        private @NotNull Locale locale;

        /**
         * Creates a {@link Builder} instance without cancel, production, research or rally commands, without order buttons and hotkeys, in
         * English.
         *
         * @param game   the game
         * @param orders the order command of the mod's command stream
         * @param names  the shown names of the content
         */
        public Builder(@NotNull Game game, @NotNull IssueOrderCommandType orders, @NotNull ContentNames names) {
            this.game   = game;
            this.orders = orders;
            this.names  = names;

            this.cancellation         = null;
            this.training             = null;
            this.construction         = null;
            this.techResearch         = null;
            this.upgradeResearch      = null;
            this.researchCancellation = null;
            this.rallying             = null;

            this.orderButtons = List.of();
            this.hotkeys      = new CommandHotkeys();
            this.locale       = Locale.ENGLISH;
        }

        /**
         * Sets the command that cancels a queue entry or a construction.
         *
         * @param cancellation the cancel command of the mod's command stream, or {@code null} for no cancel button
         * @return this instance for chaining
         */
        public @NotNull Builder setCancellation(@Nullable CancelProductionCommandType cancellation) {
            this.cancellation = cancellation;

            return this;
        }

        /**
         * Sets the commands that train and construct unit types.
         *
         * @param training     the training command of the mod's command stream, or {@code null} for no train buttons
         * @param construction the construction command of the mod's command stream, or {@code null} for no build buttons
         * @return this instance for chaining
         */
        public @NotNull Builder setProduction(@Nullable TrainUnitCommandType training, @Nullable ConstructBuildingCommandType construction) {
            this.training     = training;
            this.construction = construction;

            return this;
        }

        /**
         * Sets the commands that research techs and upgrades and cancel a research.
         *
         * @param techResearch         the tech research command, or {@code null} for no tech buttons
         * @param upgradeResearch      the upgrade research command, or {@code null} for no upgrade buttons
         * @param researchCancellation the research cancel command, or {@code null} if the cancel button does not cancel research
         * @return this instance for chaining
         */
        public @NotNull Builder setResearch(@Nullable ResearchTechCommandType techResearch, @Nullable ResearchUpgradeCommandType upgradeResearch,
                                            @Nullable CancelResearchCommandType researchCancellation) {
            this.techResearch         = techResearch;
            this.upgradeResearch      = upgradeResearch;
            this.researchCancellation = researchCancellation;

            return this;
        }

        /**
         * Sets the rally command.
         *
         * @param rallying the rally command of the mod's command stream, or {@code null} for no rally button
         * @return this instance for chaining
         */
        public @NotNull Builder setRallying(@Nullable SetRallyPointCommandType rallying) {
            this.rallying = rallying;

            return this;
        }

        /**
         * Sets the order buttons.
         *
         * @param orderButtons the order buttons in their card order, copied
         * @return this instance for chaining
         */
        public @NotNull Builder setOrderButtons(@NotNull List<@NotNull OrderButton> orderButtons) {
            this.orderButtons = List.copyOf(orderButtons);

            return this;
        }

        /**
         * Sets the hotkeys of the content, rally and cancel buttons.
         *
         * @param hotkeys the hotkeys
         * @return this instance for chaining
         */
        public @NotNull Builder setHotkeys(@NotNull CommandHotkeys hotkeys) {
            this.hotkeys = hotkeys;

            return this;
        }

        /**
         * Sets the locale of the engine labels.
         *
         * @param locale the locale
         * @return this instance for chaining
         */
        public @NotNull Builder setLocale(@NotNull Locale locale) {
            this.locale = locale;

            return this;
        }

        /**
         * Builds a {@link StandardCommandCardSource} instance.
         *
         * @return the built {@link StandardCommandCardSource} instance
         */
        public @NotNull StandardCommandCardSource build() {
            return new StandardCommandCardSource(this);
        }
    }

    private static @NotNull CommandButton createButton(@NotNull String label, @Nullable Hotkey hotkey, @NotNull CommandAction action,
                                                       CommandButton.@NotNull IconLookup icon) {
        return new CommandButton.Builder(label, action).setHotkey(hotkey).setIcon(icon).build();
    }

    /**
     * Converts a hotkey to its compared form: its modifiers within {@link StandardCommandIssuer#COMPARED_MODIFIERS}, and for a character the
     * key that types it on a US layout, if one does.
     *
     * @param hotkey the hotkey
     * @return the compared hotkey
     */
    private static @NotNull Hotkey toComparedHotkey(@NotNull Hotkey hotkey) {
        int modifiers = hotkey.getModifiers() & StandardCommandIssuer.COMPARED_MODIFIERS;
        Key key = hotkey.findDefaultKey();

        return key != null ? Hotkey.of(key, modifiers) : hotkey.withModifiers(modifiers);
    }


    private final @NotNull Game game;
    private final @NotNull ContentNames names;
    private final @NotNull CommandHotkeys hotkeys;
    private final @NotNull HudTexts texts;

    private final @Nullable TrainUnitCommandType training;
    private final @Nullable ConstructBuildingCommandType construction;
    private final @Nullable ResearchTechCommandType techResearch;
    private final @Nullable ResearchUpgradeCommandType upgradeResearch;

    private final @NotNull List<@NotNull OrderButton> orderButtons;
    private final @NotNull List<@NotNull OrderAction> orderActions;

    private final @Nullable CancelAction cancelAction;
    private final @Nullable RallyAction rallyAction;

    private final @NotNull PlayerActions actions;
    private final @NotNull ProductionSystem production;
    private final @NotNull RequirementSystem requirements;
    private final @NotNull TypeTable<UnitType> unitTypes;

    private final @NotNull Map<@NotNull UnitType, @NotNull TrainAction> trainActions;
    private final @NotNull Map<@NotNull UnitType, @NotNull ConstructAction> constructActions;
    private final @NotNull Map<@NotNull TechType, @NotNull ResearchAction> techActions;

    /**
     * Creates a {@link StandardCommandCardSource} instance with the settings of a builder.
     *
     * @param builder the builder
     */
    protected StandardCommandCardSource(@NotNull Builder builder) {
        Game game = builder.game;
        CancelProductionCommandType cancellation = builder.cancellation;
        SetRallyPointCommandType rallying = builder.rallying;

        this.game    = game;
        this.names   = builder.names;
        this.hotkeys = builder.hotkeys;
        this.texts   = new HudTexts(builder.locale);

        this.training        = builder.training;
        this.construction    = builder.construction;
        this.techResearch    = builder.techResearch;
        this.upgradeResearch = builder.upgradeResearch;

        this.orderButtons = builder.orderButtons;
        this.orderActions = new ArrayList<>(builder.orderButtons.size());

        this.cancelAction = cancellation != null ? new CancelAction(game, cancellation, builder.researchCancellation) : null;
        this.rallyAction  = rallying != null ? new RallyAction(game, rallying) : null;

        this.actions      = game.getPlayerActions();
        this.production   = game.getSystem(ProductionSystem.KEY);
        this.requirements = game.getSystem(RequirementSystem.KEY);
        this.unitTypes    = game.getContent().getTable(UnitType.KIND);

        this.trainActions     = new HashMap<>();
        this.constructActions = new HashMap<>();
        this.techActions      = new HashMap<>();

        for (OrderButton button : builder.orderButtons) {
            this.orderActions.add(new OrderAction(game, builder.orders, button.getOrderType(), button.findPointOrderType(), button.isTargeted()));
        }
    }

    /**
     * @return the action of the cancel button, or {@code null} without a cancel command
     */
    public @Nullable CancelAction findCancelAction() {
        return this.cancelAction;
    }

    /**
     * @return the action of the rally button, or {@code null} without a rally command
     */
    public @Nullable RallyAction findRallyAction() {
        return this.rallyAction;
    }

    /**
     * @return the hotkeys of the content, rally and cancel buttons
     */
    public @NotNull CommandHotkeys getHotkeys() {
        return this.hotkeys;
    }


    /**
     * Creates the buttons for a selection.
     *
     * @param player    the local player
     * @param selection the selected units in selection order, not empty
     * @param capacity  the number of cells of the command card, the maximum button count
     * @return the buttons; a button without a cell takes the next free cell row by row
     */
    @Override
    public @NotNull List<@NotNull CommandButton> createButtons(@NotNull Player player, @NotNull List<@NotNull Unit> selection, int capacity) {
        List<CommandButton> buttons = new ArrayList<>();
        Set<Hotkey> usedKeys = new HashSet<>();
        Unit first = null;

        for (Unit unit : selection) {
            if (unit.findOwner() == player && unit.findType() != null) {
                first = unit;

                break;
            }
        }

        if (first == null) {
            return buttons;
        }

        CancelAction cancel = this.cancelAction;
        String cancelLabel = this.texts.get(HudText.COMMAND_CANCEL);
        CommandButton.IconLookup cancelIcon = icons -> icons.find(HudIcons.COMMAND, HudIcons.CANCEL_COMMAND);

        if (first.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION) {
            if (cancel != null) {
                this.addButton(buttons, usedKeys, capacity, createButton(cancelLabel, this.hotkeys.findCancelHotkey(), cancel, cancelIcon));
            }

            return buttons;
        }

        for (int index = 0; index < this.orderButtons.size(); index++) {
            OrderButton button = this.orderButtons.get(index);
            OrderAction action = this.orderActions.get(index);
            OrderType shown = button.getOrderType();

            if (this.isShown(button, action, player, selection)) {
                this.addButton(buttons, usedKeys, capacity, createButton(button.getLabel(), button.findHotkey(), action,
                                                                         icons -> icons.find(HudIcons.ORDER, shown)));
            }
        }

        this.addProductionButtons(buttons, usedKeys, capacity, player, first);
        this.addResearchButtons(buttons, usedKeys, capacity, player, first);

        RallyAction rally = this.rallyAction;

        if (rally != null && rally.isProducer(first)) {
            this.addButton(buttons, usedKeys, capacity, createButton(this.texts.get(HudText.COMMAND_RALLY), this.hotkeys.findRallyHotkey(), rally,
                                                                     icons -> icons.find(HudIcons.COMMAND, HudIcons.RALLY_COMMAND)));
        }

        if (cancel != null && cancel.canCancel(player, first)) {
            // The cancel button takes the last cell of a full card.
            if (buttons.size() >= capacity) {
                buttons.removeLast();
            }

            this.addButton(buttons, usedKeys, capacity, createButton(cancelLabel, this.hotkeys.findCancelHotkey(), cancel, cancelIcon));
        }

        return buttons;
    }

    /**
     * Checks whether a selection shows an order button: a selected unit of the player fits the button's tags and filter and may take the order
     * now or later ({@link OrderAction#checkOrder}, {@link org.fogofwarlabs.sc4j.engine.action.ActionVerdict#isAttainable}).
     *
     * @param button    the order button
     * @param action    the button's action
     * @param player    the local player
     * @param selection the selected units
     * @return {@code true} if the selection shows the button, {@code false} otherwise
     */
    private boolean isShown(@NotNull OrderButton button, @NotNull OrderAction action,
                            @NotNull Player player, @NotNull List<@NotNull Unit> selection) {
        UnitTag required = button.findRequiredTag();
        UnitTag excluded = button.findExcludedTag();

        for (Unit unit : selection) {
            UnitType type = unit.findType();

            if (unit.findOwner() != player || type == null ||
                required != null && !this.unitTypes.has(UnitProperties.TAGS, type, required) ||
                excluded != null && this.unitTypes.has(UnitProperties.TAGS, type, excluded) || !button.getFilter().accepts(unit)) {
                continue;
            }

            if (action.checkOrder(player, unit).isAttainable()) {
                return true;
            }
        }

        return false;
    }

    private void addProductionButtons(@NotNull List<@NotNull CommandButton> buttons, @NotNull Set<@NotNull Hotkey> usedKeys, int capacity,
                                      @NotNull Player player, @NotNull Unit unit) {
        TrainUnitCommandType trainCommand = this.training;
        ConstructBuildingCommandType constructCommand = this.construction;

        List<UnitType> constructions = this.actions.getConstructionOffers(unit);

        for (UnitType type : this.game.getContent().getDefinition().getTypes(UnitType.KIND).getTypes()) {
            CommandAction action = null;

            if (constructCommand != null && this.isOffered(RequirementAction.BUILD_UNIT, type, constructions, player, unit)) {
                action = this.constructActions.computeIfAbsent(type, made -> new ConstructAction(this.game, constructCommand, made));
            } else if (trainCommand != null && this.production.isOffered(unit, type)) {
                action = this.trainActions.computeIfAbsent(type, made -> new TrainAction(this.game, trainCommand, made));
            }

            if (action != null) {
                this.addButton(buttons, usedKeys, capacity, createButton(this.names.getName(type), this.hotkeys.findHotkey(type), action,
                                                                         icons -> icons.find(HudIcons.UNIT, type)));
            }
        }
    }

    private void addResearchButtons(@NotNull List<@NotNull CommandButton> buttons, @NotNull Set<@NotNull Hotkey> usedKeys, int capacity,
                                    @NotNull Player player, @NotNull Unit unit) {
        ResearchTechCommandType techCommand = this.techResearch;
        ResearchUpgradeCommandType upgradeCommand = this.upgradeResearch;

        if (techCommand != null) {
            for (TechType tech : this.game.getContent().getDefinition().getTypes(TechType.KIND).getTypes()) {
                if (this.isOffered(RequirementAction.RESEARCH_TECH, tech, this.actions.getResearchOffers(unit), player, unit)) {
                    ResearchAction action = this.techActions.computeIfAbsent(tech,
                                                                             researched -> ResearchAction.ofTech(this.game, techCommand, researched));

                    this.addButton(buttons, usedKeys, capacity, createButton(this.names.getName(tech), this.hotkeys.findHotkey(tech), action,
                                                                             icons -> icons.find(HudIcons.TECH, tech)));
                }
            }
        }

        if (upgradeCommand != null) {
            for (UpgradeType upgrade : this.game.getContent().getDefinition().getTypes(UpgradeType.KIND).getTypes()) {
                if (this.isOffered(RequirementAction.RESEARCH_UPGRADE, upgrade, this.actions.getUpgradeOffers(unit), player, unit)) {
                    ResearchAction action = ResearchAction.ofUpgrade(this.game, upgradeCommand, upgrade, player);

                    this.addButton(buttons, usedKeys, capacity, createButton(this.names.getName(upgrade), this.hotkeys.findHotkey(upgrade), action,
                                                                             icons -> icons.find(HudIcons.UPGRADE, upgrade)));
                }
            }
        }
    }

    /**
     * Checks whether a unit of a player is offered a content type: the offers of its type list it and its requirement can be met.
     */
    private <T extends ContentType> boolean isOffered(@NotNull RequirementAction<T> action, @NotNull T type, @NotNull List<@NotNull T> offers,
                                                      @NotNull Player player, @NotNull Unit unit) {
        return offers.contains(type) && this.requirements.check(action, type, player, unit).isAttainable();
    }

    private void addButton(@NotNull List<@NotNull CommandButton> buttons, @NotNull Set<@NotNull Hotkey> usedKeys, int capacity,
                           @NotNull CommandButton button) {
        if (buttons.size() >= capacity) {
            return;
        }

        Hotkey hotkey = button.findHotkey();
        boolean free = hotkey == null || usedKeys.add(toComparedHotkey(hotkey));

        buttons.add(free ? button : createButton(button.getLabel(), null, button.getAction(), button::findIcon));
    }
}
