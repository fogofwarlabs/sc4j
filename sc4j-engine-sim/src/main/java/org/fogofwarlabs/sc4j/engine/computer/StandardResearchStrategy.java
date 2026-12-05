package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Researches for a computer player by simple rules: the engine default {@link ResearchStrategy}. In every decision it starts at most one research:
 * at the first completed structure ({@link UnitTag#STRUCTURE}) of the player in pool order that may start one now, the first tech of the content
 * in content order it may research ({@link PlayerActions#checkResearch}), else the next level of the first upgrade it may research
 * ({@link PlayerActions#checkUpgrade}). The checks hold the requirements, the costs and whether the structure researches already, so the
 * strategy researches what the content offers once the player can pay it.
 */
public final class StandardResearchStrategy implements ResearchStrategy {
    private final @NotNull List<@NotNull TechType> techs;
    private final @NotNull List<@NotNull UpgradeType> upgrades;

    /**
     * Creates a {@link StandardResearchStrategy} instance over the techs and upgrades of the game's content; it keeps no state between
     * decisions.
     *
     * @param context the context of the computer player, whose game's content lists the techs and upgrades
     */
    public StandardResearchStrategy(@NotNull ComputerContext context) {
        this.techs    = context.getGame().getContent().getDefinition().getTypes(TechType.KIND).getTypes();
        this.upgrades = context.getGame().getContent().getDefinition().getTypes(UpgradeType.KIND).getTypes();
    }


    /**
     * Makes this strategy's decisions of one decision of the computer player.
     * <p>
     * Starts at most one research, as the class description says.
     *
     * @param context what the computer player knows and acts through, refreshed for this decision
     */
    @Override
    public void decide(@NotNull ComputerContext context) {
        if (this.techs.isEmpty() && this.upgrades.isEmpty()) {
            return;
        }

        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);
        Player player = context.getPlayer();

        for (Unit producer = units.getFirstUsed(); producer != null; producer = units.getNextUsed(producer)) {
            UnitType type = producer.getType();

            if (producer.getOwner() != player || type == null || !producer.isComplete() ||
                !context.getUnitTypes().has(UnitProperties.TAGS, type, UnitTag.STRUCTURE)) {
                continue;
            }

            if (this.startResearch(context, producer)) {
                return;
            }
        }
    }

    private boolean startResearch(@NotNull ComputerContext context, @NotNull Unit producer) {
        PlayerActions actions = context.getActions();
        ActionRequest request = context.getRequest();

        for (TechType tech : this.techs) {
            if (actions.checkResearch(request, producer, tech).isAllowed()) {
                return actions.research(request, producer, tech).isAllowed();
            }
        }

        for (UpgradeType upgrade : this.upgrades) {
            if (actions.checkUpgrade(request, producer, upgrade).isAllowed()) {
                return actions.upgrade(request, producer, upgrade).isAllowed();
            }
        }

        return false;
    }
}
