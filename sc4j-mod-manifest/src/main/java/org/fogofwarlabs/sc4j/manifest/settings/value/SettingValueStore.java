package org.fogofwarlabs.sc4j.manifest.settings.value;

import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.manifest.settings.DirectorySetting;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads and saves the values of one mod's settings: the value of a non-shared setting in the mod's settings value file
 * ({@code userdata/mods/<modId>/settings.json}) under its key, the value of a shared setting in the shared settings value file
 * ({@code userdata/shared-settings.json}) under its shared name. Both files have the {@link SettingValuesFile} format; the shared file is read
 * and written only if the schema has shared settings.
 */
@ClosedToMods("Use ModContext.getSettings.")
public final class SettingValueStore {
    private final @NotNull SettingsSchema schema;

    private final @NotNull SettingValuesFile modFile;
    private final @NotNull SettingValuesFile sharedFile;

    private final boolean shared;

    /**
     * Creates a {@link SettingValueStore} instance.
     *
     * @param schema     the mod's settings schema
     * @param modFile    the mod's settings value file
     * @param sharedFile the install's shared settings value file
     */
    public SettingValueStore(@NotNull SettingsSchema schema, @NotNull SettingValuesFile modFile, @NotNull SettingValuesFile sharedFile) {
        boolean anyShared = false;

        for (SettingDefinition<?> definition : schema.getDefinitions()) {
            anyShared |= definition.findSharedName() != null;
        }

        this.schema = schema;

        this.modFile    = modFile;
        this.sharedFile = sharedFile;

        this.shared = anyShared;
    }

    /**
     * @return the schema of the settings the store reads and saves
     */
    public @NotNull SettingsSchema getSchema() {
        return this.schema;
    }

    /**
     * @return the mod's settings value file
     */
    public @NotNull SettingValuesFile getModFile() {
        return this.modFile;
    }

    /**
     * @return the install's shared settings value file
     */
    public @NotNull SettingValuesFile getSharedFile() {
        return this.sharedFile;
    }

    /**
     * Reads the saved values of the mod's settings.
     *
     * @return the parsed values by setting key, in schema order; a setting without a saved value has no entry
     * @throws IOException            if a file exists but cannot be read
     * @throws SettingValuesException if a file is not valid JSON or not in the settings value format
     */
    public @NotNull Map<@NotNull String, @NotNull Object> read() throws IOException, SettingValuesException {
        return this.resolve(InstallationRecords.NONE);
    }

    /**
     * Reads the saved values of the mod's settings and fills each {@code directory} setting without a saved value that declares
     * {@code detect} with the directory the computer's records give ({@link DirectorySetting#detect}). A detected directory is saved to its file.
     *
     * @param records the computer's installation records
     * @return the parsed values by setting key, in schema order; a setting without a saved or detected value has no entry
     * @throws IOException            if a file exists but cannot be read, or a detected directory cannot be saved
     * @throws SettingValuesException if a file is not valid JSON or not in the settings value format
     */
    public @NotNull Map<@NotNull String, @NotNull Object> resolve(@NotNull InstallationRecords records) throws IOException, SettingValuesException {
        Map<String, Object> modValues = new LinkedHashMap<>(this.modFile.read());
        Map<String, Object> sharedValues = this.shared ? new LinkedHashMap<>(this.sharedFile.read()) : new LinkedHashMap<>();
        Map<String, Object> values = new LinkedHashMap<>();
        boolean modDetected = false;
        boolean sharedDetected = false;

        for (SettingDefinition<?> definition : this.schema.getDefinitions()) {
            String sharedName = definition.findSharedName();
            Map<String, Object> source = sharedName == null ? modValues : sharedValues;
            String name = sharedName == null ? definition.getName() : sharedName;
            Object value = source.get(name);
            DirectorySetting directory = value == null && definition instanceof DirectorySetting setting ? setting : null;
            String detected = directory == null ? null : directory.detect(records);

            if (directory != null && detected != null) {
                value = directory.toJson(detected);
                source.put(name, value);
                modDetected |= sharedName == null;
                sharedDetected |= sharedName != null;
            }

            if (value != null) {
                values.put(definition.getName(), value);
            }
        }

        if (modDetected) {
            this.modFile.write(modValues);
        }

        if (sharedDetected) {
            this.sharedFile.write(sharedValues);
        }

        return values;
    }

    /**
     * Saves values: the values of the mod's own settings replace the mod's settings value file, and the value of each shared setting
     * replaces its value in the shared settings value file, whose values of other names stay. A shared setting without a value removes its
     * saved value. Values without a setting are not saved.
     *
     * @param savedValues the JSON values by setting key, as the settings value file stores them
     * @throws IOException            if a file cannot be read or written
     * @throws SettingValuesException if the existing shared settings value file is not valid JSON or not in the settings value format
     */
    public void write(@NotNull Map<@NotNull String, ?> savedValues) throws IOException, SettingValuesException {
        this.write(this.schema, savedValues);
    }

    /**
     * Saves the values of some of the store's settings: each setting of the written schema is saved as {@link #write(Map)} saves it, and every
     * other setting keeps the value its settings value file holds. A mod settings value file that is not valid JSON or not in the settings value
     * format keeps no value and is replaced.
     *
     * @param written     the settings whose values are saved; a setting the store does not hold is not saved
     * @param savedValues the JSON values by setting key, as the settings value file stores them
     * @throws IOException            if a file cannot be read or written
     * @throws SettingValuesException if the existing shared settings value file is not valid JSON or not in the settings value format
     */
    public void write(@NotNull SettingsSchema written, @NotNull Map<@NotNull String, ?> savedValues) throws IOException, SettingValuesException {
        Map<String, Object> keptValues = this.readKeptValues(written);
        Map<String, Object> modValues = new LinkedHashMap<>();
        Map<String, Object> sharedValues = this.shared ? new LinkedHashMap<>(this.sharedFile.read()) : new LinkedHashMap<>();

        for (SettingDefinition<?> definition : this.schema.getDefinitions()) {
            String sharedName = definition.findSharedName();
            boolean saved = written.findDefinition(definition.getName()) != null;
            Object value = saved ? savedValues.get(definition.getName()) : keptValues.get(definition.getName());

            if (sharedName == null && value != null) {
                modValues.put(definition.getName(), value);
            } else if (sharedName != null && saved && value == null) {
                sharedValues.remove(sharedName);
            } else if (sharedName != null && saved) {
                sharedValues.put(sharedName, value);
            }
        }

        this.modFile.write(modValues);

        if (this.shared) {
            this.sharedFile.write(sharedValues);
        }
    }

    /**
     * Reads the values of the mod's own settings that a save of some settings keeps.
     *
     * @param written the settings whose values are saved
     * @return the values of the mod's settings value file, empty when all the mod's own settings are written or the file holds no settings values
     * @throws IOException if the file exists but cannot be read
     */
    private @NotNull Map<@NotNull String, @NotNull Object> readKeptValues(@NotNull SettingsSchema written) throws IOException {
        boolean keeping = false;

        for (SettingDefinition<?> definition : this.schema.getDefinitions()) {
            keeping |= definition.findSharedName() == null && written.findDefinition(definition.getName()) == null;
        }

        if (!keeping) {
            return Map.of();
        }

        try {
            return this.modFile.read();
        } catch (SettingValuesException exception) {
            return Map.of();
        }
    }
}
