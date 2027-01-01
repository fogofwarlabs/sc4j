package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/**
 * Finds classes by name and members the way the Java virtual machine resolves them, from class files. It loads no class.
 * <p>
 * The JDK is the one that runs the check. The engine and its libraries are the resources of a class loader. A table of a mod adds the classes
 * of the mod and of the mods it requires in the order its class loader searches them; only the packages of {@link ModAccess#isReserved} come
 * from below.
 */
public final class ClassTable {
    private static final @NotNull String CLASS_SUFFIX = ".class";
    /**
     * The classes whose methods have one descriptor per call, so that only the name counts.
     */
    private static final @NotNull Set<@NotNull String> SIGNATURE_POLYMORPHIC = Set.of("java/lang/invoke/MethodHandle", "java/lang/invoke/VarHandle");

    /**
     * Holds a member with the class that declares it.
     */
    public static final class Resolved {
        private final @NotNull ClassSummary owner;
        private final @NotNull MemberSummary member;

        private Resolved(@NotNull ClassSummary owner, @NotNull MemberSummary member) {
            this.owner  = owner;
            this.member = member;
        }

        /**
         * @return the class that declares the member
         */
        public @NotNull ClassSummary getOwner() {
            return this.owner;
        }

        /**
         * @return the member
         */
        public @NotNull MemberSummary getMember() {
            return this.member;
        }
    }


    private final @NotNull ClassLoader engine;
    private final @Nullable ClassTable below;
    private final @NotNull Map<@NotNull String, @NotNull ClassSummary> modClasses;

    private final @NotNull Map<@NotNull String, @NotNull Optional<ClassSummary>> found;

    /**
     * Creates a {@link ClassTable} instance of the JDK and the engine.
     *
     * @param engine a class loader with the engine's class files as resources
     */
    public ClassTable(@NotNull ClassLoader engine) {
        this(engine, null, Map.of());
    }

    /**
     * Creates a {@link ClassTable} instance.
     *
     * @param engine     a class loader with the engine's class files as resources
     * @param below      the table of the JDK and the engine, or {@code null} if this is that table
     * @param modClasses the classes of a mod and its required mods by internal name
     */
    private ClassTable(@NotNull ClassLoader engine, @Nullable ClassTable below, @NotNull Map<@NotNull String, @NotNull ClassSummary> modClasses) {
        this.engine     = engine;
        this.below      = below;
        this.modClasses = modClasses;

        this.found = new HashMap<>();
    }

    /**
     * Creates the {@link ClassTable} instance of a mod over this table.
     *
     * @param classes the classes of the mod and its required mods by internal name
     * @return the created {@link ClassTable} instance
     */
    @NotNull ClassTable withMod(@NotNull Map<@NotNull String, @NotNull ClassSummary> classes) {
        return new ClassTable(this.engine, this, classes);
    }

    /**
     * Finds a class.
     *
     * @param className the internal name
     * @return the class, or {@code null} if there is none
     */
    public @Nullable ClassSummary find(@NotNull String className) {
        ClassSummary modClass = this.modClasses.get(className);

        if (modClass != null) {
            return modClass;
        }

        return this.below != null ? this.below.find(className) : this.found.computeIfAbsent(className, this::read).orElse(null);
    }

    private @NotNull Optional<ClassSummary> read(@NotNull String className) {
        ClassSummary.Origin origin = ClassSummary.Origin.JDK;
        InputStream resource = ClassLoader.getPlatformClassLoader().getResourceAsStream(className + CLASS_SUFFIX);

        if (resource == null) {
            origin   = ClassSummary.Origin.ENGINE;
            resource = this.engine.getResourceAsStream(className + CLASS_SUFFIX);
        }

        if (resource == null) {
            return Optional.empty();
        }

        try (InputStream input = resource) {
            return Optional.of(ClassSummary.read(input.readAllBytes(), origin));
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception, "The class {0} of the engine cannot be read.", className);
        }
    }

    /**
     * Resolves a member reference: a method in the class and its superclasses first, then in all their interfaces, a field in each class with
     * its interfaces before the superclass.
     *
     * @param ownerName  the class the reference names, not an array
     * @param name       the member name
     * @param descriptor the member descriptor
     * @return the member and the class that declares it, or {@code null} if there is none
     */
    public @Nullable Resolved resolve(@NotNull String ownerName, @NotNull String name, @NotNull String descriptor) {
        ClassSummary owner = this.find(ownerName);

        if (owner == null) {
            return null;
        }

        return descriptor.startsWith("(") ? this.resolveMethod(owner, name, descriptor) : this.resolveField(owner, name + descriptor);
    }

    private @Nullable Resolved resolveMethod(@NotNull ClassSummary owner, @NotNull String name, @NotNull String descriptor) {
        String key = name + descriptor;

        for (ClassSummary type : this.findSuperclasses(owner)) {
            MemberSummary method = type.getMembers().get(key);

            if (method == null && SIGNATURE_POLYMORPHIC.contains(type.getName())) {
                method = type.getMembers().values().stream().filter(member -> member.getName().equals(name)).findFirst().orElse(null);
            }

            if (method != null) {
                return new Resolved(type, method);
            }
        }

        Resolved resolved = null;

        for (ClassSummary type : this.findSupertypes(owner.getName())) {
            MemberSummary method = type.isInterface() ? type.getMembers().get(key) : null;

            // A class inherits only the instance methods of its interfaces, and one with code before one without.
            if (method != null && method.isOverridable() && (resolved == null || resolved.member.isAbstract() && !method.isAbstract())) {
                resolved = new Resolved(type, method);
            }
        }

        return resolved;
    }

    private @Nullable Resolved resolveField(@NotNull ClassSummary owner, @NotNull String key) {
        for (ClassSummary type : this.findSuperclasses(owner)) {
            Resolved resolved = this.resolveInterfaceField(type, key);

            if (resolved != null) {
                return resolved;
            }
        }

        return null;
    }

    /**
     * Finds a field in a type and the interfaces it names, without its superclass.
     */
    private @Nullable Resolved resolveInterfaceField(@NotNull ClassSummary owner, @NotNull String key) {
        Set<String> searched = new HashSet<>();
        Deque<ClassSummary> open = new ArrayDeque<>(List.of(owner));

        while (!open.isEmpty()) {
            ClassSummary type = open.poll();
            MemberSummary field = type.getMembers().get(key);

            if (field != null) {
                return new Resolved(type, field);
            }

            for (String name : type.getInterfaceNames()) {
                ClassSummary superinterface = this.find(name);

                if (superinterface != null && searched.add(name)) {
                    open.add(superinterface);
                }
            }
        }

        return null;
    }

    /**
     * Lists a class and its superclasses. One that is not found ends the list.
     */
    private @NotNull Collection<@NotNull ClassSummary> findSuperclasses(@NotNull ClassSummary type) {
        Map<String, ClassSummary> superclasses = new LinkedHashMap<>();
        ClassSummary next = type;

        while (next != null && superclasses.putIfAbsent(next.getName(), next) == null) {
            next = next.findSuperName() == null ? null : this.find(next.findSuperName());
        }

        return superclasses.values();
    }

    /**
     * Lists the superclasses and interfaces of a class, direct and indirect, each once. A type that is not found is left out.
     *
     * @param className the internal name
     * @return the supertypes without the class itself, nearer ones first
     */
    public @NotNull Collection<@NotNull ClassSummary> findSupertypes(@NotNull String className) {
        Map<String, ClassSummary> supertypes = new LinkedHashMap<>();
        Deque<String> open = new ArrayDeque<>(List.of(className));

        while (!open.isEmpty()) {
            ClassSummary type = this.find(open.poll());

            if (type == null || supertypes.putIfAbsent(type.getName(), type) != null) {
                continue;
            }

            if (type.findSuperName() != null) {
                open.add(type.findSuperName());
            }

            open.addAll(type.getInterfaceNames());
        }

        supertypes.remove(className);

        return supertypes.values();
    }
}
