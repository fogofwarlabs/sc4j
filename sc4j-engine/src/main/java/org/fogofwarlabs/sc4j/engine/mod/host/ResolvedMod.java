package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.manifest.ModArchive;
import org.fogofwarlabs.sc4j.manifest.ModJar;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Holds an opened mod jar with its manifest and the opened jars of the mods it requires.
 */
final class ResolvedMod {
    private final @NotNull ModJar jar;
    private final @NotNull ModArchive archive;
    private final @NotNull List<@NotNull ResolvedMod> required;

    /**
     * Creates a {@link ResolvedMod} instance.
     *
     * @param jar      the opened mod jar
     * @param archive  its validated manifest
     * @param required the required mods, in the order of the requirements
     */
    ResolvedMod(@NotNull ModJar jar, @NotNull ModArchive archive, @NotNull List<@NotNull ResolvedMod> required) {
        this.jar      = jar;
        this.archive  = archive;
        this.required = List.copyOf(required);
    }

    /**
     * @return the opened mod jar
     */
    @NotNull ModJar getJar() {
        return this.jar;
    }

    /**
     * @return the validated manifest with the path of the jar
     */
    @NotNull ModArchive getArchive() {
        return this.archive;
    }

    /**
     * @return the mods the manifest requires, in the order of the requirements
     */
    @NotNull List<@NotNull ResolvedMod> getRequired() {
        return this.required;
    }

    /**
     * Lists the mods this one requires, directly and indirectly, each once.
     *
     * @return the required mods in the order the class loader searches them: the requirements of a mod before the mod
     */
    @NotNull List<@NotNull ResolvedMod> collectRequired() {
        Set<ResolvedMod> collected = new LinkedHashSet<>();

        for (ResolvedMod mod : this.required) {
            collected.addAll(mod.collectRequired());
            collected.add(mod);
        }

        return new ArrayList<>(collected);
    }
}
