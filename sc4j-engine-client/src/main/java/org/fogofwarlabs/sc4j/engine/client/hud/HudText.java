package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.base.text.TranslatedText;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Names the texts of the engine HUD by their translation key: refusals, command card labels and costs, the selection panel's stats, the replay
 * panel and the waiting dialog. The texts are in the HUD catalog of this package ({@code hud.properties} in English, one file per other
 * language); a text with {@code {0}}, {@code {1}}, ... takes its values ({@link HudTexts#format}). The HUD widgets read the texts of the run's
 * locale from the {@link HudTexts} their screen hands them; content names come from the game's
 * {@link org.fogofwarlabs.sc4j.engine.client.view.ContentNames}.
 */
public enum HudText implements TranslatedText {
    /**
     * The end of a message line, around the line: {@code {0}.}.
     */
    MESSAGE,
    /**
     * The refusal of a requirement that misses completed units: {@code Needs {0}}, the unit type's name.
     */
    REFUSAL_NEEDS,
    /**
     * The refusal of a missing resource or capacity: {@code Not enough {0}}, the kind's name.
     */
    REFUSAL_NOT_ENOUGH,
    /**
     * The refusal of a requirement that names nothing the player can get, or of an action the unit cannot do now.
     */
    REFUSAL_NOT_AVAILABLE,
    /**
     * The refusal of a full queue.
     */
    REFUSAL_QUEUE_FULL,
    /**
     * The refusal of an action the unit already does.
     */
    REFUSAL_BUSY,
    /**
     * The refusal of a site that does not take the building.
     */
    REFUSAL_INVALID_SITE,

    /**
     * The label of the cancel button.
     */
    COMMAND_CANCEL,
    /**
     * The label of the rally button.
     */
    COMMAND_RALLY,
    /**
     * One part of a cost: {@code {0} {1}}, the amount and the kind's name.
     */
    COST,
    /**
     * The separator between the parts of a cost.
     */
    COST_SEPARATOR,

    /**
     * The armour of the selected unit: {@code Armor {0}}.
     */
    SELECTION_ARMOR,
    /**
     * The weapon damage and kills of the selected unit: {@code Damage {0}   Kills {1}}.
     */
    SELECTION_DAMAGE,
    /**
     * The construction progress of the selected building: {@code Building {0}%}.
     */
    SELECTION_BUILDING,
    /**
     * The research progress of the selected unit: {@code {0} {1}%}, the researched type's name and the percent.
     */
    SELECTION_RESEARCH,
    /**
     * What the selected worker carries: {@code Carrying {0} {1}}, the amount and the kind's name.
     */
    SELECTION_CARRYING,
    /**
     * What the selected resource container holds: {@code {0} {1}}, the amount and the kind's name.
     */
    SELECTION_HOLDING,

    /**
     * The label of the replay's pause button.
     */
    REPLAY_PAUSE,
    /**
     * The label of the replay's play button.
     */
    REPLAY_PLAY,
    /**
     * The label of the replay's slower button.
     */
    REPLAY_SLOWER,
    /**
     * The label of the replay's faster button.
     */
    REPLAY_FASTER,
    /**
     * The status of a paused replay.
     */
    REPLAY_PAUSED,
    /**
     * The status of a replay at its end.
     */
    REPLAY_END,
    /**
     * The replay's speed: {@code x{0}}.
     */
    REPLAY_SPEED,

    /**
     * The title of the network waiting dialog.
     */
    WAITING_TITLE,
    /**
     * The label of the waiting dialog's drop button.
     */
    WAITING_DROP,
    /**
     * The name of a waited participant without a name: {@code Player {0}}.
     */
    WAITING_PLAYER,
    /**
     * The name of a waited observer.
     */
    WAITING_OBSERVER;

    private static final @NotNull String KEY_PREFIX = "hud.";


    private final @NotNull String translationKey;

    HudText() {
        this.translationKey = KEY_PREFIX + this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * @return the key of the text in the HUD catalog, {@code hud.} and the lowercase name
     */
    @Override
    public @NotNull String getTranslationKey() {
        return this.translationKey;
    }
}
