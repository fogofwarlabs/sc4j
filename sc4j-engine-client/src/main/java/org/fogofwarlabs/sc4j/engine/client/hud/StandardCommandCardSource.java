package org.fogofwarlabs.sc4j.engine.client.hud;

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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Creates the command card of a selection from the game's content and rules: the engine default {@link CommandCardSource}. It decides no rule
 * itself; what a unit is offered comes from the game's requirements and checks ({@link ProductionOffers},
 * {@link OrderAction#checkOrder}), and a refused offer shows disabled with the verdict in its tooltip. The buttons, in this order, up to the
 * card's cells:
 * <ul>
 *     <li>the mod's {@link OrderButton}s that a selected unit of the local player may take now or later and whose tags it fits, each an
 *     {@link OrderAction} for every selected unit;</li>
 *     <li>for the first selected unit of the local player, in content order, every unit type the game's rules let it construct
 *     ({@link ConstructAction}) or train ({@link TrainAction}), then every tech and upgrade they let it research ({@link ResearchAction}), each
 *     with the commands the source has;</li>
 *     <li>a rally button ({@link #getRallyAction}) when the source has a rally command and that unit is a producer
 *     ({@link ProductionOffers#isProducer});</li>
 *     <li>a cancel button ({@link #getCancelAction}) when the game's rules let the player cancel what that unit makes
 *     ({@link CancelAction#canCancel}), in the last cell of a full card; a building under construction shows only the cancel button.</li>
 * </ul>
 * An order button keeps its own hotkey; a content button, the rally and the cancel button take theirs from the {@link CommandHotkeys}
 * ({@link Builder#setHotkeys}, the game's key bindings). A button whose hotkey an earlier button of the card uses, as the game screen's command
 * bindings compare it (the modifiers of {@link StandardCommandIssuer#COMPARED_MODIFIERS}; a character as the key that types it on a US layout,
 * {@link Hotkey#findDefaultKey}), shows without hotkey. Labels are the content's shown names and the engine texts of the source's locale
 * ({@link HudText#COMMAND_RALLY}, {@link HudText#COMMAND_CANCEL}).
 */
public final class StandardCommandCardSource implements CommandCardSource {
    /**
     * Builds {@link StandardCommandCardSource} instances.
     */
    public static final class Builder {
        private final @NotNull Game game;
        private final @NotNull IssueOrderCommandType orders;
        private final @NotNull CancelProductionCommandType cancellation;
        private final @NotNull ContentNames names;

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
         * Creates a {@link Builder} instance without production, research or rally commands, without order buttons and hotkeys, in English.
         *
         * @param game         the game
         * @param orders       the order command of the mod's command stream
         * @param cancellation the cancel command of the mod's command stream
         * @param names        the shown names of the content
         */
        public Builder(@NotNull Game game, @NotNull IssueOrderCommandType orders, @NotNull CancelProductionCommandType cancellation,
                       @NotNull ContentNames names) {
            this.game         = game;
            this.orders       = orders;
            this.cancellation = cancellation;
            this.names        = names;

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
         * Sets the hotkeys of the content, rally and cancel buttons, for example from the game's key bindings.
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
        return CommandButton.builder(label, action).setHotkey(hotkey).setIcon(icon).build();
    }

    /**
     * Finds the hotkey as the game screen's command bindings compare it: its modifiers within {@link StandardCommandIssuer#COMPARED_MODIFIERS},
     * and for a character the key that types it on a US layout, if one does.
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

    private final @NotNull CancelAction cancelAction;
    private final @Nullable RallyAction rallyAction;

    private final @NotNull ProductionOffers offers;
    private final @NotNull TypeTable<UnitType> unitTypes;

    private final @NotNull Map<@NotNull UnitType, @NotNull TrainAction> trainActions;
    private final @NotNull Map<@NotNull UnitType, @NotNull ConstructAction> constructActions;
    private final @NotNull Map<@NotNull TechType, @NotNull ResearchAction> techActions;

    private StandardCommandCardSource(@NotNull Builder builder) {
        Game game = builder.game;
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

        this.cancelAction = new CancelAction(game, builder.cancellation, builder.researchCancellation);
        this.rallyAction  = rallying != null ? new RallyAction(game, rallying) : null;

        this.offers    = new ProductionOffers(game);
        this.unitTypes = game.getContent().getTable(UnitType.KIND);

        this.trainActions     = new HashMap<>();
        this.constructActions = new HashMap<>();
        this.techActions      = new HashMap<>();

        for (OrderButton button : builder.orderButtons) {
            this.orderActions.add(new OrderAction(game, builder.orders, button.getOrderType(), button.getPointOrderType(), button.isTargeted()));
        }
    }

    /**
     * @return the action of the cancel button, which the queue panel cancels its slots with
     */
    public @NotNull CancelAction getCancelAction() {
        return this.cancelAction;
    }

    /**
     * @return the action of the rally button, which a mod's right press on the map may share, or {@code null} without a rally command
     */
    public @Nullable RallyAction getRallyAction() {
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
     * @param capacity  the number of cells of the command card, which the buttons must not exceed
     * @return the buttons; a button that names its cell shows there, the others take the free cells row by row
     */
    @Override
    public @NotNull List<@NotNull CommandButton> createButtons(@NotNull Player player, @NotNull List<@NotNull Unit> selection, int capacity) {
        List<CommandButton> buttons = new ArrayList<>();
        Set<Hotkey> usedKeys = new HashSet<>();
        Unit first = null;

        for (Unit unit : selection) {
            if (unit.getOwner() == player && unit.getType() != null) {
                first = unit;

                break;
            }
        }

        if (first == null) {
            return buttons;
        }

        String cancelLabel = this.texts.get(HudText.COMMAND_CANCEL);
        CommandButton.IconLookup cancelIcon = icons -> icons.find(HudIcons.COMMAND, HudIcons.CANCEL_COMMAND);

        if (first.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION) {
            this.addButton(buttons, usedKeys, capacity, createButton(cancelLabel, this.hotkeys.getCancelHotkey(), this.cancelAction, cancelIcon));

            return buttons;
        }

        for (int index = 0; index < this.orderButtons.size(); index++) {
            OrderButton button = this.orderButtons.get(index);
            OrderAction action = this.orderActions.get(index);
            OrderType shown = button.getOrderType();

            if (this.isShown(button, action, player, selection)) {
                this.addButton(buttons, usedKeys, capacity, createButton(button.getLabel(), button.getHotkey(), action,
                                                                         icons -> icons.find(HudIcons.ORDER, shown)));
            }
        }

        this.addProductionButtons(buttons, usedKeys, capacity, player, first);
        this.addResearchButtons(buttons, usedKeys, capacity, player, first);

        RallyAction rally = this.rallyAction;

        if (rally != null && this.offers.isProducer(first)) {
            this.addButton(buttons, usedKeys, capacity, createButton(this.texts.get(HudText.COMMAND_RALLY), this.hotkeys.getRallyHotkey(), rally,
                                                                     icons -> icons.find(HudIcons.COMMAND, HudIcons.RALLY_COMMAND)));
        }

        if (this.cancelAction.canCancel(player, first)) {
            // The cancel button takes the last cell of a full card.
            if (buttons.size() >= capacity) {
                buttons.removeLast();
            }

            this.addButton(buttons, usedKeys, capacity, createButton(cancelLabel, this.hotkeys.getCancelHotkey(), this.cancelAction, cancelIcon));
        }

        return buttons;
    }

    /**
     * Checks whether a selection shows an order button: a selected unit of the player fits the button's tags and may take the order now or
     * later ({@link OrderAction#checkOrder}, {@link org.fogofwarlabs.sc4j.engine.action.ActionVerdict#isAttainable}).
     */
    private boolean isShown(@NotNull OrderButton button, @NotNull OrderAction action,
                            @NotNull Player player, @NotNull List<@NotNull Unit> selection) {
        UnitTag required = button.getRequiredTag();
        UnitTag excluded = button.getExcludedTag();

        for (Unit unit : selection) {
            UnitType type = unit.getType();

            if (unit.getOwner() != player || type == null ||
                required != null && !this.unitTypes.has(UnitProperties.TAGS, type, required) ||
                excluded != null && this.unitTypes.has(UnitProperties.TAGS, type, excluded)) {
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

        for (UnitType type : this.game.getContent().getDefinition().getTypes(UnitType.KIND).getTypes()) {
            CommandAction action = null;

            if (constructCommand != null && this.offers.isConstructionOffered(player, unit, type)) {
                action = this.constructActions.computeIfAbsent(type, made -> new ConstructAction(this.game, constructCommand, made));
            } else if (trainCommand != null && this.offers.isTrainingOffered(player, unit, type)) {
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
                if (this.offers.isResearchOffered(player, unit, tech)) {
                    ResearchAction action = this.techActions.computeIfAbsent(tech,
                                                                             researched -> ResearchAction.ofTech(this.game, techCommand, researched));

                    this.addButton(buttons, usedKeys, capacity, createButton(this.names.getName(tech), this.hotkeys.findHotkey(tech), action,
                                                                             icons -> icons.find(HudIcons.TECH, tech)));
                }
            }
        }

        if (upgradeCommand != null) {
            for (UpgradeType upgrade : this.game.getContent().getDefinition().getTypes(UpgradeType.KIND).getTypes()) {
                if (this.offers.isUpgradeOffered(player, unit, upgrade)) {
                    ResearchAction action = ResearchAction.ofUpgrade(this.game, upgradeCommand, upgrade, player);

                    this.addButton(buttons, usedKeys, capacity, createButton(this.names.getName(upgrade), this.hotkeys.findHotkey(upgrade), action,
                                                                             icons -> icons.find(HudIcons.UPGRADE, upgrade)));
                }
            }
        }
    }

    private void addButton(@NotNull List<@NotNull CommandButton> buttons, @NotNull Set<@NotNull Hotkey> usedKeys, int capacity,
                           @NotNull CommandButton button) {
        if (buttons.size() >= capacity) {
            return;
        }

        Hotkey hotkey = button.getHotkey();
        boolean free = hotkey == null || usedKeys.add(toComparedHotkey(hotkey));

        buttons.add(free ? button : createButton(button.getLabel(), null, button.getAction(), button::findIcon));
    }
}
