package org.fogofwarlabs.sc4j.launcher;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.install.runtime.InstalledRuntimeProgram;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeCommand;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeProcess;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeProgram;
import org.fogofwarlabs.sc4j.launcher.catalog.ModCatalog;
import org.fogofwarlabs.sc4j.launcher.catalog.ModEntry;
import org.fogofwarlabs.sc4j.launcher.catalog.ModIssue;
import org.fogofwarlabs.sc4j.launcher.catalog.ModStatus;
import org.fogofwarlabs.sc4j.launcher.launch.RuntimeCommandLine;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModToolEntry;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.runtime.link.RuntimeArguments;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Runs the launcher command {@code tool [<options>] [<mod id> [<tool id> [<arguments>...]]]}: the mod tools that installed mods declare in
 * their manifests ({@code tools}).
 * <p>
 * Without a mod id it lists the tools of every installed mod with their descriptions; with a mod id only the tools of that mod. With a tool
 * id it runs the tool without the mod in a runtime process of its own ({@link #createCommand}) that shares the standard input, output
 * and error of the launcher and works in the caller's current folder, and returns the tool's exit status. The options say what the tool may
 * do besides using what its arguments name ({@link RuntimeArguments#ALLOW_OPTION}). A mod that is not installed, a mod with an error and an
 * unknown tool are refused with a short message.
 */
final class ToolCommand {
    /**
     * The launcher command that lists and runs mod tools.
     */
    static final @NotNull String COMMAND = "tool";

    /**
     * The usage of the command.
     */
    static final @NotNull String USAGE = "tool [--allow <permission>]... [<mod id> [<tool id> [<arguments>...]]]";

    private static final int OPTION_WORDS = 2;
    private static final int MOD_ID_ARGUMENT = 0;
    private static final int TOOL_ID_ARGUMENT = 1;
    private static final int FIRST_TOOL_ARGUMENT = 2;

    private static final int SUCCESS_STATUS = 0;
    private static final int FAILURE_STATUS = 1;
    private static final int USAGE_STATUS = 2;

    private static final @NotNull String LIST_FORMAT = "%-20s %-20s %s";
    private static final @NotNull String DESCRIPTION_LANGUAGE = "en";

    /**
     * Starts the Java process of a tool and waits for its end.
     */
    @FunctionalInterface
    interface ToolStarter {
        /**
         * Runs a tool.
         *
         * @param command the tool's command
         * @return the tool's exit status
         * @throws IOException          if the process cannot be started
         * @throws InterruptedException if the wait is interrupted
         */
        int run(@NotNull RuntimeCommand command) throws IOException, InterruptedException;
    }

    /**
     * Lists or runs mod tools. The status is {@code 1} if the mods cannot be listed, the mod has an error, or the tool cannot be started or is
     * interrupted, and {@code 2} for an unknown mod or tool or a wrong option.
     *
     * @param install the install
     * @param words   the words after {@value #COMMAND}: the options, then the arguments
     * @param output  the stream that receives the lists
     * @param errors  the stream that receives the messages of a refused command
     * @param starter the starter that runs a tool, normally {@link #startProcess}
     * @return the tool's exit status if a tool ran, {@code 0} after a list, else {@code 1} or {@code 2}
     */
    static int run(@NotNull InstallLayout install, @NotNull List<@NotNull String> words, @NotNull PrintStream output,
                   @NotNull PrintStream errors, @NotNull ToolStarter starter) {
        ModCatalog catalog;

        try {
            catalog = LauncherMain.readCatalog(install, InstallationRecords.NONE);
        } catch (IOException exception) {
            errors.println(Exceptions.format("The mods folder cannot be listed: {0}", exception.getMessage()));

            return FAILURE_STATUS;
        }

        int optionWords = countOptionWords(words);
        List<String> options = words.subList(0, optionWords);
        List<String> arguments = words.subList(optionWords, words.size());

        if (arguments.isEmpty()) {
            printTools(catalog, null, output);

            return SUCCESS_STATUS;
        }

        String modId = arguments.get(MOD_ID_ARGUMENT);
        ModEntry entry = findMod(catalog, modId);
        ModManifest manifest = entry == null ? null : entry.findManifest();

        if (entry == null || manifest == null) {
            errors.println(Exceptions.format("No mod {0} is installed in {1}.", modId, catalog.getModsDirectory()));

            return USAGE_STATUS;
        }

        if (entry.getStatus() == ModStatus.ERROR) {
            errors.println(Exceptions.format("The mod {0} cannot run:", modId));

            for (ModIssue issue : entry.getIssues()) {
                errors.println(issue.describeDetail());
            }

            return FAILURE_STATUS;
        }

        if (arguments.size() <= TOOL_ID_ARGUMENT) {
            printTools(catalog, modId, output);

            return SUCCESS_STATUS;
        }

        String toolId = arguments.get(TOOL_ID_ARGUMENT);
        ModToolEntry tool = manifest.findTool(toolId);

        if (tool == null) {
            errors.println(Exceptions.format("The mod {0} has no tool {1}.", modId, toolId));
            printTools(catalog, modId, errors);

            return USAGE_STATUS;
        }

        RuntimeCommand command;

        try {
            command = createCommand(install, modId, entry.getJar(), tool, options, arguments.subList(FIRST_TOOL_ARGUMENT, arguments.size()),
                                    RuntimeProgram.getCurrentJavaHome(), OperatingSystemUtils.isCurrentSystemWindows());
        } catch (IllegalArgumentException exception) {
            errors.println(exception.getMessage());

            return USAGE_STATUS;
        }

        Path missingProgram = command.getProgram().findMissingFile();

        if (missingProgram != null) {
            errors.println(Exceptions.format("SC4J files are incomplete: {0} is missing.", missingProgram));

            return FAILURE_STATUS;
        }

        try {
            return starter.run(command);
        } catch (IOException exception) {
            errors.println(Exceptions.format("The tool cannot be started: {0}", exception.getMessage()));

            return FAILURE_STATUS;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            errors.println("The tool was interrupted.");

            return FAILURE_STATUS;
        }
    }

    /**
     * Creates the command that runs a mod tool: the install's runtime program with the mod's files and the tool's id and arguments. The runtime
     * runs the tool without the mod:
     * {@snippet lang = "text":
     * <java home>/bin/java <the lines of <install>/runtime/bin/sc4j-runtime.launch, ${APP_HOME} being <install>/runtime>
     *     --install <install> --mod <mod jar>
     *     --settings <install>/userdata/mods/<modId>/settings.json --storage <install>/userdata/mods/<modId> --log <install>/userdata/logs/<modId>
     *     <options> --tool <tool id> -- <tool arguments>
     *}
     *
     * @param install       the install
     * @param modId         the id of the mod that declares the tool, which names its settings file, storage and log folders
     * @param modJar        the jar of the mod
     * @param tool          the tool
     * @param options       the options of the command, each with its value
     * @param toolArguments the arguments passed to the tool
     * @param javaHome      the Java runtime that runs the runtime
     * @param windows       whether the runtime runs on Windows (Java program {@code java.exe})
     * @return the created {@link RuntimeCommand} instance, without a working folder
     * @throws IllegalArgumentException if an option has no value or a wrong one
     */
    static @NotNull RuntimeCommand createCommand(@NotNull InstallLayout install, @NotNull String modId, @NotNull Path modJar,
                                                 @NotNull ModToolEntry tool, @NotNull List<@NotNull String> options,
                                                 @NotNull List<@NotNull String> toolArguments,
                                                 @NotNull Path javaHome, boolean windows) {
        List<String> runtimeArguments = new ArrayList<>(options);

        runtimeArguments.addAll(RuntimeCommandLine.createModArguments(install, install.getModLayout(modId), modJar)
                                                  .setTool(tool.getId())
                                                  .addModArguments(toolArguments)
                                                  .build()
                                                  .toArguments());

        // The runtime's own parser checks the options and writes the paths in them in full.
        RuntimeArguments checked = RuntimeArguments.parse(runtimeArguments.toArray(String[]::new));

        return new RuntimeCommand.Builder(InstalledRuntimeProgram.create(install, javaHome, windows)).addArguments(checked.toArguments()).build();
    }

    /**
     * Counts the words of the options before the mod id, each option with its value.
     */
    private static int countOptionWords(@NotNull List<@NotNull String> words) {
        int count = 0;

        while (count < words.size() && words.get(count).equals(RuntimeArguments.ALLOW_OPTION)) {
            count += OPTION_WORDS;
        }

        return Math.min(count, words.size());
    }

    /**
     * Runs a tool in a Java process that shares the standard input, output and error of this process and works in its current folder, and
     * waits for its end. The JVM's temporary folder is created first.
     *
     * @param command the tool's command
     * @return the tool's exit status
     * @throws IOException          if the temporary folder cannot be created or the process cannot be started
     * @throws InterruptedException if the wait is interrupted, in which case the process is stopped
     */
    static int startProcess(@NotNull RuntimeCommand command) throws IOException, InterruptedException {
        RuntimeProcess process = RuntimeProcess.startInheritingOutput(command);

        try {
            return process.waitFor();
        } catch (InterruptedException exception) {
            process.stop();

            throw exception;
        }
    }

    /**
     * Finds the first installed mod with an id. With several jars of the id, the found mod has an error.
     *
     * @param catalog the mods of the install
     * @param modId   the mod id
     * @return the mod, or {@code null} if no installed mod has the id
     */
    private static @Nullable ModEntry findMod(@NotNull ModCatalog catalog, @NotNull String modId) {
        for (ModEntry entry : catalog.getEntries()) {
            ModManifest manifest = entry.findManifest();

            if (manifest != null && manifest.getId().equals(modId)) {
                return entry;
            }
        }

        return null;
    }

    /**
     * Prints one line per tool with its mod id, its tool id and its English description, of every installed mod or of one.
     *
     * @param catalog the mods of the install
     * @param modId   the id of the mod whose tools are printed, or {@code null} for every mod
     * @param output  the stream that receives the lines
     */
    private static void printTools(@NotNull ModCatalog catalog, @Nullable String modId, @NotNull PrintStream output) {
        boolean found = false;

        for (ModEntry entry : catalog.getEntries()) {
            ModManifest manifest = entry.findManifest();

            if (manifest == null || modId != null && !manifest.getId().equals(modId)) {
                continue;
            }

            for (ModToolEntry tool : manifest.getTools()) {
                LocalizedText description = tool.findDescription();

                output.println(String.format(Locale.ROOT, LIST_FORMAT, manifest.getId(), tool.getId(),
                                             description == null ? "" : description.get(DESCRIPTION_LANGUAGE)).stripTrailing());
                found = true;
            }
        }

        if (!found) {
            output.println(modId == null ? "No installed mod has tools." : Exceptions.format("The mod {0} has no tools.", modId));
        }
    }


    private ToolCommand() {
    }
}
