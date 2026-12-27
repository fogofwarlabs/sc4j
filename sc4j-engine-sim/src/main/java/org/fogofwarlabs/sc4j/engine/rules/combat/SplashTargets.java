package org.fogofwarlabs.sc4j.engine.rules.combat;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Names which units around a hit the splash of a weapon reaches ({@link WeaponProperties#SPLASH_TARGETS}). The primary target of the hit always
 * takes its share; the attacking unit never does. A data file writes the value by its name.
 */
public enum SplashTargets {
    /**
     * Only the enemies of the attacker ({@link PlayerRelations#isEnemy}); without an attacker, every unit.
     */
    ENEMIES("enemies"),
    /**
     * Every unit, the attacker's own and allied units included.
     */
    ALL("all");

    /**
     * Finds splash targets by the name a data file names them by.
     *
     * @param name the name, such as {@code "all"}
     * @return the splash targets, or {@code null} if no value has the name
     */
    public static @Nullable SplashTargets find(@NotNull String name) {
        for (SplashTargets targets : values()) {
            if (targets.name.equals(name)) {
                return targets;
            }
        }

        return null;
    }

    /**
     * Reads splash targets from a data file: their name.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves content ids, unused
     * @return the splash targets
     * @throws IOException if the value is not the name of splash targets
     */
    public static @NotNull SplashTargets readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        SplashTargets targets = value instanceof String name ? find(name) : null;

        if (targets == null) {
            throw Exceptions.newIOException("{0}: expected \"enemies\" or \"all\", found {1}.", location, value);
        }

        return targets;
    }


    private final @NotNull String name;

    SplashTargets(@NotNull String name) {
        this.name = name;
    }

    /**
     * @return the name a data file names the value by, such as {@code "all"}
     */
    public @NotNull String getName() {
        return this.name;
    }
}
