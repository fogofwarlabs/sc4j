package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.check.ModAccess;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Creates the class loader of a mod jar ({@link ModClassLoader}) and the entries of a mod, the classes its manifest names: the mod and its tools.
 * Every failure to create an entry becomes a {@link ModException} that names the mod and the reason.
 */
final class ModLoader {
    /**
     * Creates an entry of a mod. The entry class must be a concrete class that implements the type of the entry and has a public constructor without
     * arguments; with the class loader of a mod jar it must be in that jar.
     *
     * @param <T>         the type of the entry
     * @param type        the interface the entry class implements
     * @param entry       the binary name of the entry class
     * @param classLoader the class loader of the mod's classes
     * @param origin      the mod jar or the mod id, which a failure names
     * @return the created entry
     * @throws ModException if the entry class is missing or breaks these rules, or its constructor fails
     */
    static <T> @NotNull T createEntry(@NotNull Class<T> type, @NotNull String entry, @NotNull ClassLoader classLoader,
                                      @NotNull Object origin) throws ModException {
        Class<?> entryClass;

        try {
            entryClass = Class.forName(entry, false, classLoader);
        } catch (ClassNotFoundException | LinkageError exception) {
            throw ModException.create(exception, "The entry class {0} of {1} cannot be loaded: {2}", entry, origin, exception.toString());
        }

        if (classLoader instanceof ModClassLoader && entryClass.getClassLoader() != classLoader) {
            throw ModException.create("The entry class {0} of {1} is not in the mod jar.", entry, origin);
        }

        if (!type.isAssignableFrom(entryClass)) {
            throw ModException.create("The entry class {0} of {1} does not implement {2}.", entry, origin, type.getName());
        }

        if (entryClass.isInterface() || Modifier.isAbstract(entryClass.getModifiers())) {
            throw ModException.create("The entry class {0} of {1} is not a concrete class.", entry, origin);
        }

        Constructor<? extends T> constructor;

        try {
            constructor = entryClass.asSubclass(type).getConstructor();
        } catch (NoSuchMethodException exception) {
            throw ModException.create(exception, "The entry class {0} of {1} has no public constructor without arguments.", entry, origin);
        }

        try {
            return constructor.newInstance();
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause() != null ? exception.getCause() : exception;

            throw ModException.create(cause, "The constructor of the entry class {0} of {1} failed: {2}", entry, origin, cause.toString());
        } catch (ReflectiveOperationException | LinkageError exception) {
            throw ModException.create(exception, "The entry class {0} of {1} cannot be created: {2}", entry, origin, exception.toString());
        }
    }


    private final @NotNull ClassLoader parent;
    private final @NotNull ModAccess access;

    /**
     * Creates a {@link ModLoader} instance.
     *
     * @param parent the class loader that provides the JDK and the engine to mods
     * @param access what belongs to the parent
     */
    ModLoader(@NotNull ClassLoader parent, @NotNull ModAccess access) {
        this.parent = parent;
        this.access = access;
    }

    /**
     * Creates the class loader of a checked mod over the class loaders of the mods it requires; a mod required twice gets one class loader.
     *
     * @param mod the mod with the mods it requires
     * @return the created class loader
     */
    @NotNull ModClassLoader createClassLoader(@NotNull ResolvedMod mod) {
        return this.createClassLoader(mod, new HashMap<>());
    }

    private @NotNull ModClassLoader createClassLoader(@NotNull ResolvedMod mod, @NotNull Map<@NotNull ResolvedMod, @NotNull ModClassLoader> created) {
        ModClassLoader known = created.get(mod);

        if (known != null) {
            return known;
        }

        List<ModClassLoader> requiredLoaders = new ArrayList<>();

        for (ResolvedMod required : mod.getRequired()) {
            requiredLoaders.add(this.createClassLoader(required, created));
        }

        String modId = mod.getArchive().getManifest().getId();
        ModClassLoader classLoader = new ModClassLoader(modId, mod.getJar(), this.access, requiredLoaders, this.parent);

        created.put(mod, classLoader);

        return classLoader;
    }
}
