package org.fogofwarlabs.sc4j.base.permission;

import org.jetbrains.annotations.NotNull;

import java.lang.annotation.*;

/**
 * Keeps an engine element open to mods although its code reaches outside the mod folder: it checks the {@link Permissions} of the run, or what
 * it reaches cannot be chosen by the caller. It holds for the same elements as {@link ClosedToMods}.
 *
 * @see ClosedToMods
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.PACKAGE, ElementType.TYPE, ElementType.CONSTRUCTOR, ElementType.METHOD, ElementType.FIELD})
public @interface OpenToMods {
    /**
     * @return why a mod may use it, such as {@code Checks Permission.ofNetwork().}
     */
    @NotNull String value();
}
