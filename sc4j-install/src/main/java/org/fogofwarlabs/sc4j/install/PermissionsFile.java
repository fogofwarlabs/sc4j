package org.fogofwarlabs.sc4j.install;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.AtomicFileUtils;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.base.json.JsonWriterUtils;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionKind;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads and writes what the user allowed for always, {@code userdata/permissions.json}:
 * {@snippet lang = "json":
 * {
 *   "format": 1,
 *   "permissions": [
 *     {"mod": "my-mod", "kind": "READ_FOLDER", "location": "C:\\Games\\Example"},
 *     {"mod": "my-mod", "kind": "NETWORK"}
 *   ]
 * }
 *}
 * Only the launcher writes it; the runtime reads it once at the start of a run. The file lies outside every mod's folder.
 */
public final class PermissionsFile {
    /**
     * The format that is read and written.
     */
    public static final int FORMAT = 1;

    private static final @NotNull String FORMAT_FIELD = "format";
    private static final @NotNull String PERMISSIONS_FIELD = "permissions";
    private static final @NotNull String MOD_FIELD = "mod";
    private static final @NotNull String KIND_FIELD = "kind";
    private static final @NotNull String LOCATION_FIELD = "location";

    private final @NotNull Path path;

    /**
     * Creates a {@link PermissionsFile} instance.
     *
     * @param path the file path, normally {@code <install>/userdata/permissions.json}
     */
    public PermissionsFile(@NotNull Path path) {
        this.path = path;
    }

    /**
     * Reads the permissions of one mod.
     *
     * @param modId the mod id
     * @return its permissions, in the order of the file
     * @throws IOException if the file exists but cannot be read or is not a permissions file of format {@value #FORMAT}
     */
    public @NotNull List<@NotNull Permission> read(@NotNull String modId) throws IOException {
        return this.read().stream().filter(entry -> entry.getModId().equals(modId)).map(ModPermission::getPermission).toList();
    }

    private @NotNull List<@NotNull ModPermission> read() throws IOException {
        byte[] contents;

        try {
            contents = Files.readAllBytes(this.path);
        } catch (NoSuchFileException exception) {
            return List.of();
        }

        JsonObjectReader file = JsonObjectReader.parse(contents, this.path.toString());
        long format = file.getLong(FORMAT_FIELD);

        if (format != FORMAT) {
            throw Exceptions.newIOException("Invalid permissions file {0}: expected format {1}, found {2}", this.path, FORMAT, format);
        }

        List<?> array = JsonObjectReader.toArray(file.get(PERMISSIONS_FIELD), file.getLocation(PERMISSIONS_FIELD));
        List<ModPermission> entries = new ArrayList<>(array.size());

        for (int index = 0; index < array.size(); index++) {
            String location = JsonObjectReader.getElementLocation(file.getLocation(PERMISSIONS_FIELD), index);
            JsonObjectReader entry = JsonObjectReader.of(array.get(index), location);

            String modId = entry.getText(MOD_FIELD);

            try {
                PermissionKind kind = PermissionKind.valueOf(entry.getText(KIND_FIELD));

                entries.add(new ModPermission(modId, Permission.of(kind, kind == PermissionKind.NETWORK ? null : entry.getText(LOCATION_FIELD))));
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIOException(exception, "Invalid permissions file {0}: {1}: {2}", this.path, location, exception.getMessage());
            }
        }

        return entries;
    }

    /**
     * Adds permissions of a mod. A permission that another one of the mod covers is not kept beside it.
     *
     * @param modId       the mod id
     * @param permissions the permissions the user allowed for always
     * @throws IOException if the file cannot be read or written
     */
    public synchronized void add(@NotNull String modId, @NotNull List<@NotNull Permission> permissions) throws IOException {
        List<ModPermission> entries = new ArrayList<>(this.read());

        for (Permission permission : permissions) {
            if (entries.stream().anyMatch(entry -> entry.getModId().equals(modId) && entry.getPermission().covers(permission))) {
                continue;
            }

            entries.removeIf(entry -> entry.getModId().equals(modId) && permission.covers(entry.getPermission()));
            entries.add(new ModPermission(modId, permission));
        }

        this.write(entries);
    }

    /**
     * Removes one permission of a mod; the next run asks again.
     *
     * @param modId      the mod id
     * @param permission the permission
     * @throws IOException if the file cannot be read or written
     */
    public synchronized void remove(@NotNull String modId, @NotNull Permission permission) throws IOException {
        List<ModPermission> entries = new ArrayList<>(this.read());

        if (entries.removeIf(entry -> entry.getModId().equals(modId) && entry.getPermission().equals(permission))) {
            this.write(entries);
        }
    }

    /**
     * Removes every permission of a mod.
     *
     * @param modId the mod id
     * @throws IOException if the file cannot be read or written
     */
    public synchronized void removeMod(@NotNull String modId) throws IOException {
        List<ModPermission> entries = new ArrayList<>(this.read());

        if (entries.removeIf(entry -> entry.getModId().equals(modId))) {
            this.write(entries);
        }
    }

    private void write(@NotNull List<@NotNull ModPermission> entries) throws IOException {
        Map<String, Object> object = new LinkedHashMap<>();
        List<Object> array = new ArrayList<>(entries.size());

        for (ModPermission entry : entries) {
            Map<String, Object> fields = new LinkedHashMap<>();
            String location = entry.getPermission().findLocation();

            fields.put(MOD_FIELD, entry.getModId());
            fields.put(KIND_FIELD, entry.getPermission().getKind().name());

            if (location != null) {
                fields.put(LOCATION_FIELD, location);
            }

            array.add(fields);
        }

        object.put(FORMAT_FIELD, (long) FORMAT);
        object.put(PERMISSIONS_FIELD, array);

        AtomicFileUtils.write(this.path, JsonWriterUtils.write(object).getBytes(StandardCharsets.UTF_8));
    }
}
