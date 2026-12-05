package org.fogofwarlabs.sc4j.launcher.launch;

import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.ModToolEntry;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds the command line that runs a mod tool: the runtime started as for a game ({@link RuntimeCommandLine}), with the mod's files and the
 * tool's id and arguments, so that the tool runs inside the mod's run, loaded as the runtime loads the mod:
 * {@snippet lang = "text":
 * <java home>/bin/java <the lines of <install>/runtime/bin/sc4j-runtime.launch, ${APP_HOME} being <install>/runtime>
 *     --install <install> --mod <mod jar>
 *     --settings <install>/userdata/mods/<modId>/settings.json --storage <install>/userdata/mods/<modId> --log <install>/userdata/logs/<modId>
 *     --tool <tool id> -- <tool arguments>
 *}
 * A program file the install lacks is reported by {@link #getMissingProgram()}.
 */
public final class ToolCommandLine {
    /**
     * Creates a {@link ToolCommandLine} instance for a tool of a mod of an install.
     *
     * @param install       the install
     * @param modId         the id of the mod that declares the tool, which names its settings file, storage and log folders
     * @param modJar        the jar of the mod
     * @param tool          the tool
     * @param toolArguments the arguments passed to the tool
     * @param javaHome      the Java runtime that runs the runtime
     * @param windows       whether the runtime runs on Windows (Java program {@code java.exe})
     * @return the created {@link ToolCommandLine} instance
     */
    public static @NotNull ToolCommandLine create(@NotNull InstallLayout install, @NotNull String modId, @NotNull Path modJar,
                                                  @NotNull ModToolEntry tool, @NotNull List<@NotNull String> toolArguments,
                                                  @NotNull Path javaHome, boolean windows) {
        List<String> arguments = new ArrayList<>();
        Path missingProgram = RuntimeCommandLine.addProgram(arguments, install, RuntimeCommandLine.getJavaProgram(javaHome, windows));

        arguments.addAll(RuntimeCommandLine.createModArguments(install, install.getModFiles(modId), modJar)
                                           .setTool(tool.getId())
                                           .addModArguments(toolArguments)
                                           .build()
                                           .toArguments());

        return new ToolCommandLine(arguments, missingProgram);
    }


    private final @NotNull List<@NotNull String> arguments;
    private final @Nullable Path missingProgram;

    /**
     * Creates a {@link ToolCommandLine} instance.
     *
     * @param arguments      the Java program followed by its arguments
     * @param missingProgram the program file the install lacks, or {@code null} when it has them all
     */
    private ToolCommandLine(@NotNull List<@NotNull String> arguments, @Nullable Path missingProgram) {
        this.arguments      = List.copyOf(arguments);
        this.missingProgram = missingProgram;
    }

    /**
     * @return the Java program followed by its arguments, one path per argument
     */
    public @NotNull List<@NotNull String> getArguments() {
        return this.arguments;
    }

    /**
     * @return the JVM's temporary folder the command line names, or {@code null} when it names none
     */
    public @Nullable Path getTemporaryDirectory() {
        return RuntimeCommandLine.findTemporaryDirectory(this.arguments);
    }

    /**
     * @return the Java program, the launch file or the runtime library folder that the install lacks, or {@code null} when it has them all
     */
    public @Nullable Path getMissingProgram() {
        return this.missingProgram;
    }
}
