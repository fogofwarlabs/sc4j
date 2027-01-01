package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.check.ModAccess;
import org.fogofwarlabs.sc4j.manifest.ModJar;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.net.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

/**
 * Loads the classes and resources of one mod jar. The class loaders of the mods it requires (manifest {@code requires}) are its layers below,
 * and its parent is the runtime's class loader.
 * <p>
 * A package of the JDK or of the engine modules mods see ({@link ModAccess#isReserved}) comes only from the parent. Every other class comes
 * from the required mods, in the order of the requirements, each searched with its own requirements, then from the mod jar, and never from
 * the parent: the closed engine modules and the runtime's libraries do not exist for a mod, which may bring its own copy of a library. A
 * resource comes from the mod jar first, then from the required mods, so a mod can overlay a required mod's resources.
 * <p>
 * It defines the bytes {@link ModJar#getClassFiles} holds, the ones the check read. The jar manifest has no effect.
 */
final class ModClassLoader extends ClassLoader {
    private static final @NotNull String CLASS_LOADER_NAME_PREFIX = "mod:";
    private static final @NotNull String RESOURCE_SCHEME = "mod";
    private static final @NotNull String RESOURCE_HOST = "jar";

    /**
     * Opens the URLs of this class loader's resources from the opened jar.
     */
    private final class ResourceHandler extends URLStreamHandler {
        /**
         * Opens a connection to the object referenced by the {@code URL} argument.
         *
         * @param url the URL that this connects to
         * @return a {@code URLConnection} object for the {@code URL}
         */
        @Override
        protected @NotNull URLConnection openConnection(@NotNull URL url) {
            String entryName = URI.create(url.toString()).getPath().substring(1);

            return new URLConnection(url) {
                @Override
                public void connect() {
                    this.connected = true;
                }

                @Override
                public long getContentLengthLong() {
                    try {
                        return ModClassLoader.this.jar.readEntrySize(entryName);
                    } catch (IOException exception) {
                        return -1L;
                    }
                }

                @Override
                public @NotNull InputStream getInputStream() throws IOException {
                    return ModClassLoader.this.jar.openEntry(entryName);
                }
            };
        }
    }

    static {
        registerAsParallelCapable();
    }

    private static @NotNull String findPackageName(@NotNull String internalName) {
        return internalName.substring(0, Math.max(0, internalName.lastIndexOf('/')));
    }


    private final @NotNull ModJar jar;
    private final @NotNull ModAccess access;
    private final @NotNull List<@NotNull ModClassLoader> requiredLoaders;

    /**
     * Creates a {@link ModClassLoader} instance.
     *
     * @param modId           the mod id, used as the class loader name
     * @param jar             the opened mod jar, closed by the caller after the last resource was read
     * @param access          what belongs to the parent
     * @param requiredLoaders the class loaders of the required mods, in the order of the requirements
     * @param parent          the runtime's class loader, the parent of the required mods' class loaders too
     */
    ModClassLoader(@NotNull String modId, @NotNull ModJar jar, @NotNull ModAccess access,
                   @NotNull List<@NotNull ModClassLoader> requiredLoaders, @NotNull ClassLoader parent) {
        super(CLASS_LOADER_NAME_PREFIX + modId, parent);

        this.jar             = jar;
        this.access          = access;
        this.requiredLoaders = List.copyOf(requiredLoaders);
    }

    /**
     * Loads the class with the specified binary name.
     *
     * @param name    the binary name of the class
     * @param resolve if {@code true} then resolve the class
     * @return the resulting {@code Class} object
     * @throws ClassNotFoundException if the class could not be found
     * @implSpec A class of a reserved package is loaded by the parent only, any other class by the required mods and the mod jar only.
     */
    @Override
    protected @NotNull Class<?> loadClass(@NotNull String name, boolean resolve) throws ClassNotFoundException {
        String internalName = name.replace('.', '/');
        Class<?> loaded = this.access.isReserved(findPackageName(internalName)) ? this.getParent().loadClass(name)
                                                                                : this.findLayerClass(name, internalName);

        if (loaded == null) {
            throw new ClassNotFoundException(name);
        }

        if (resolve) {
            this.resolveClass(loaded);
        }

        return loaded;
    }

    /**
     * Finds the resource with the given name.
     *
     * @param name the resource name
     * @return a {@code URL} object for reading the resource; {@code null} if the resource could not be found
     * @implSpec A resource in a reserved package comes from the parent only, any other from the mod jar, then from the required mods.
     */
    @Override
    public @Nullable URL getResource(@NotNull String name) {
        if (this.access.isReserved(findPackageName(name))) {
            return this.getParent().getResource(name);
        }

        List<URL> resources = new ArrayList<>();

        this.addLayerResources(name, resources);

        return resources.isEmpty() ? null : resources.getFirst();
    }

    /**
     * Finds all the resources with the given name.
     *
     * @param name the resource name
     * @return an enumeration of {@link URL} objects for the resource
     * @throws IOException if I/O errors occur
     * @implSpec A resource in a reserved package comes from the parent only; otherwise the mod jar's comes first, followed by the required
     *         mods'.
     */
    @Override
    public @NotNull Enumeration<URL> getResources(@NotNull String name) throws IOException {
        if (this.access.isReserved(findPackageName(name))) {
            return this.getParent().getResources(name);
        }

        List<URL> resources = new ArrayList<>();

        this.addLayerResources(name, resources);

        return Collections.enumeration(resources);
    }

    /**
     * Finds a class in the required mods, then in the mod jar.
     *
     * @param name         the binary name of the class
     * @param internalName the name with slashes
     * @return the class, or {@code null} if no layer has it
     */
    private @Nullable Class<?> findLayerClass(@NotNull String name, @NotNull String internalName) {
        for (ModClassLoader required : this.requiredLoaders) {
            Class<?> found = required.findLayerClass(name, internalName);

            if (found != null) {
                return found;
            }
        }

        synchronized (this.getClassLoadingLock(name)) {
            Class<?> loaded = this.findLoadedClass(name);

            if (loaded != null) {
                return loaded;
            }

            byte[] contents;

            try {
                contents = this.jar.getClassFiles().get(internalName);
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }

            return contents == null ? null : this.defineClass(name, contents, 0, contents.length);
        }
    }

    /**
     * Adds the resources with a name: the mod jar's, then those of the required mods.
     *
     * @param name      the resource name
     * @param resources receives the URLs of the resources
     */
    private void addLayerResources(@NotNull String name, @NotNull List<@NotNull URL> resources) {
        if (this.jar.getEntryNames().contains(name)) {
            try {
                resources.add(URL.of(new URI(RESOURCE_SCHEME, RESOURCE_HOST, "/" + name, null), new ResourceHandler()));
            } catch (URISyntaxException | MalformedURLException exception) {
                throw Exceptions.newIllegalArgumentException(exception, "Invalid resource name: {0}", name);
            }
        }

        for (ModClassLoader required : this.requiredLoaders) {
            required.addLayerResources(name, resources);
        }
    }
}
