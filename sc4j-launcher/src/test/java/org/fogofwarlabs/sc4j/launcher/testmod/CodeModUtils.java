package org.fogofwarlabs.sc4j.launcher.testmod;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Writes installs whose mods hold code: the jar of a runtime, against which the launcher checks them, and the mod jars.
 */
public final class CodeModUtils {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "%s", "name": {"en": "Example"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "%s", "requires": [%s], "tools": [{"id": "run", "entry": "org.example.RunTool"}]}
                                                    """;

    /**
     * Writes the only jar of the install's runtime. It holds the engine class that {@link OpenMod} uses.
     *
     * @param install the install
     * @return the written jar
     * @throws IOException if the jar cannot be written
     */
    public static @NotNull Path writeRuntime(@NotNull InstallLayout install) throws IOException {
        return writeRuntime(install, SemanticVersion.class);
    }

    /**
     * Writes the only jar of the install's runtime.
     *
     * @param install the install
     * @param type    the only class of the jar
     * @return the written jar
     * @throws IOException if the jar cannot be written
     */
    public static @NotNull Path writeRuntime(@NotNull InstallLayout install, @NotNull Class<?> type) throws IOException {
        Path jar = Files.createDirectories(install.getRuntimeDirectory().resolve("lib")).resolve("sc4j-base.jar");

        TestJarUtils.write(jar, Map.of(TestJarUtils.getEntryName(type), TestJarUtils.readClass(type)));

        return jar;
    }

    /**
     * Writes a mod jar.
     *
     * @param jar      the jar to write
     * @param modId    the mod id
     * @param requires the entries of the manifest's {@code requires}, empty for none
     * @param code     the only class of the mod, which its manifest names as the entry
     * @return the written jar
     * @throws IOException if the jar cannot be written
     */
    public static @NotNull Path writeMod(@NotNull Path jar, @NotNull String modId, @NotNull String requires, @NotNull Class<?> code) throws IOException {
        Files.createDirectories(jar.getParent());
        TestJarUtils.write(jar, TestJarUtils.createEntries(MANIFEST.formatted(modId, EngineVersion.CURRENT, code.getName(), requires), code));

        return jar;
    }

    /**
     * Writes the jar {@code mods/<modId>.jar} of a mod without requirements.
     *
     * @param install the install
     * @param modId   the mod id
     * @param code    the only class of the mod
     * @return the written jar
     * @throws IOException if the jar cannot be written
     */
    public static @NotNull Path writeMod(@NotNull InstallLayout install, @NotNull String modId, @NotNull Class<?> code) throws IOException {
        return writeMod(install.getModsDirectory().resolve(modId + ".jar"), modId, "", code);
    }


    private CodeModUtils() {
    }
}
