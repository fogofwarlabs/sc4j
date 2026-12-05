package org.fogofwarlabs.sc4j.engine.rules.requirement;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.table.PlayerTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/**
 * Names what a player asks to do with a type when a requirement is checked: an open key a mod declares once, as a constant, with the content kind
 * of the types it applies to and an optional built-in condition every check of the action tests first. The engine actions are the constants of
 * this class; a mod declares its own the same way. Actions compare by identity.
 *
 * @param <T> the identity type of the types the action applies to
 */
public final class RequirementAction<T extends ContentType> {
    /**
     * The pattern of an action name: letters, digits, {@code _}, {@code -} and {@code .}; declared before the engine actions, whose creation
     * checks their names.
     */
    private static final @NotNull Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.-]+");

    /**
     * Build, train or morph a unit type: the unit type must be available to the player ({@link PlayerProperties#UNIT_AVAILABLE}).
     */
    public static final @NotNull RequirementAction<UnitType> BUILD_UNIT = new RequirementAction<>("build-unit", UnitType.KIND,
                                                                                                  RequirementAction::checkUnitAvailable);
    /**
     * Research the next level of an upgrade: the player's level must be below the player's maximum level.
     */
    public static final @NotNull RequirementAction<UpgradeType> RESEARCH_UPGRADE = new RequirementAction<>("research-upgrade", UpgradeType.KIND,
                                                                                                           RequirementAction::checkUpgradeLevel);
    /**
     * Research a tech: the tech must be available to the player and not researched yet.
     */
    public static final @NotNull RequirementAction<TechType> RESEARCH_TECH = new RequirementAction<>("research-tech", TechType.KIND,
                                                                                                     RequirementAction::checkTechResearchable);
    /**
     * Use a researched tech: the player must have researched it.
     */
    public static final @NotNull RequirementAction<TechType> USE_TECH = new RequirementAction<>("use-tech", TechType.KIND,
                                                                                                RequirementAction::checkTechResearched);
    /**
     * Issue an order; no built-in condition.
     */
    public static final @NotNull RequirementAction<OrderType> ISSUE_ORDER = new RequirementAction<>("issue-order", OrderType.KIND, null);

    private static int getPlayerRow(@NotNull RequirementContext context, @NotNull PlayerTable<?> table) {
        return context.getPlayer().getIndex() * table.getTypeCount() + context.getTypeIndex();
    }

    private static @NotNull RequirementResult checkUnitAvailable(@NotNull RequirementContext context) {
        PlayerTable<UnitType> units = context.getContent().getPlayerTable(UnitType.KIND);
        BooleanColumn available = units.getColumn(PlayerProperties.UNIT_AVAILABLE);

        return available.get(getPlayerRow(context, units)) ? StandardRequirementResult.MET : StandardRequirementResult.UNAVAILABLE;
    }

    private static @NotNull RequirementResult checkUpgradeLevel(@NotNull RequirementContext context) {
        PlayerTable<UpgradeType> upgrades = context.getContent().getPlayerTable(UpgradeType.KIND);
        IntColumn levels = upgrades.getColumn(PlayerProperties.UPGRADE_LEVEL);
        IntColumn maximumLevels = upgrades.getColumn(PlayerProperties.MAXIMUM_UPGRADE_LEVEL);
        int row = getPlayerRow(context, upgrades);

        return levels.get(row) < maximumLevels.get(row) ? StandardRequirementResult.MET : StandardRequirementResult.MAXIMUM_LEVEL_REACHED;
    }

    private static @NotNull RequirementResult checkTechResearchable(@NotNull RequirementContext context) {
        PlayerTable<TechType> techs = context.getContent().getPlayerTable(TechType.KIND);
        int row = getPlayerRow(context, techs);

        if (!techs.getColumn(PlayerProperties.TECH_AVAILABLE).get(row)) {
            return StandardRequirementResult.UNAVAILABLE;
        }

        return techs.getColumn(PlayerProperties.TECH_RESEARCHED).get(row)
               ? StandardRequirementResult.ALREADY_RESEARCHED
               : StandardRequirementResult.MET;
    }

    private static @NotNull RequirementResult checkTechResearched(@NotNull RequirementContext context) {
        PlayerTable<TechType> techs = context.getContent().getPlayerTable(TechType.KIND);

        return techs.getColumn(PlayerProperties.TECH_RESEARCHED).get(getPlayerRow(context, techs))
               ? StandardRequirementResult.MET
               : StandardRequirementResult.MISSING_TECH;
    }


    private final @NotNull String name;
    private final @NotNull ContentKind<T> subjectKind;
    private final @Nullable RequirementCondition baseCondition;

    /**
     * Creates a {@link RequirementAction} instance.
     *
     * @param name          the name in data files and diagnostics
     * @param subjectKind   the kind of the types the action applies to
     * @param baseCondition the condition every check of the action tests first, or {@code null} for none
     * @throws IllegalArgumentException if the name is not a valid action name
     */
    public RequirementAction(@NotNull String name, @NotNull ContentKind<T> subjectKind, @Nullable RequirementCondition baseCondition) {
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid requirement action name: {0}", name);
        }

        this.name          = name;
        this.subjectKind   = subjectKind;
        this.baseCondition = baseCondition;
    }

    /**
     * @return the name in data files and diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the kind of the types the action applies to
     */
    public @NotNull ContentKind<T> getSubjectKind() {
        return this.subjectKind;
    }

    /**
     * @return the condition every check of the action tests first, or {@code null} for none
     */
    public @Nullable RequirementCondition getBaseCondition() {
        return this.baseCondition;
    }


    /**
     * @return the action name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
