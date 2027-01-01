package org.fogofwarlabs.sc4j.base.permission;

import org.jetbrains.annotations.NotNull;

import java.lang.annotation.*;

/**
 * Closes an engine element to mods: a mod that names it is refused before it starts. Everything else that is public in a module mods see is
 * open to them.
 * <p>
 * It marks what reaches outside the mod folder without asking the {@link Permissions} of the run. A member whose descriptor names a refused
 * JDK type, such as {@link java.nio.file.Path}, is closed without a mark. A mark on a class holds for its members and nested classes, a mark
 * on a package for its classes; the nearest mark counts.
 *
 * @see OpenToMods
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.PACKAGE, ElementType.TYPE, ElementType.CONSTRUCTOR, ElementType.METHOD, ElementType.FIELD})
public @interface ClosedToMods {
    /**
     * @return what a mod uses instead or why it is closed, shown to mod authors, such as {@code Use LocalFile.}
     */
    @NotNull String value();
}
