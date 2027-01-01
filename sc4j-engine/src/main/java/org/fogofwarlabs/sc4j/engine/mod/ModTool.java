package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;

/**
 * Runs a command line tool of a mod, such as a data check or an export, without the mod: an entry of the manifest's {@code tools} names the class,
 * which needs a public constructor without arguments, and the mod host runs it by its id ({@link ModHost#runTool}, {@code sc4j-runtime --tool <id>},
 * or the launcher command {@code tool <mod id> <tool id>}). The mod's entry class is neither created nor loaded. A job on the loaded mod is a
 * {@link ModTask}.
 */
public interface ModTool {
    /**
     * Runs the tool to its end. The tool closes what it opens; the mod host closes the context's work scope afterwards.
     * <p>
     * A required setting may have no value ({@link SettingValues#hasValue}), and changed settings are not saved.
     *
     * @param context the manifest, settings, files, logger, translator, locale and arguments of the run
     * @return the tool's exit status, {@code 0} for success
     * @throws ModException if the tool refuses its arguments or fails
     */
    int run(@NotNull ModContext context) throws ModException;
}
