package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.lang.module.ModuleFinder;
import java.lang.module.ModuleReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Answers what mods may name: the open part of the JDK ({@code jdk-access.txt}, written by hand), the packages of the engine modules mods see
 * ({@code engine-packages.txt}, written by the build) without the elements marked closed, and the classes of mods.
 * <p>
 * The check of a mod, the class loader of a mod and the check of the engine's own build ask this one class.
 */
public final class ModAccess {
    private static final @NotNull String JDK_RESOURCE = "jdk-access.txt";
    private static final @NotNull String ENGINE_RESOURCE = "engine-packages.txt";
    private static final @NotNull String LINE_BREAK = "\\R";

    private static final @NotNull String JAVA_PREFIX = "java/";
    private static final @NotNull String PACKAGE_MARK_CLASS = "/package-info";
    private static final @NotNull String HIDDEN_HINT = "It is not a part of the engine that mods see.";
    private static final @NotNull String DESCRIPTOR_FORMAT = "It names {0}. {1}";

    /**
     * Reads the lists of this engine version.
     *
     * @return the created {@link ModAccess} instance
     * @throws IllegalStateException if a list is missing or unreadable
     */
    public static @NotNull ModAccess read() {
        return new ModAccess(new JdkAccessList(readLines(JDK_RESOURCE)), readLines(ENGINE_RESOURCE));
    }

    private static @NotNull List<@NotNull String> readLines(@NotNull String resource) {
        try (InputStream input = ModAccess.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw Exceptions.newIllegalStateException("Missing resource {0} of {1}", resource, ModAccess.class.getName());
            }

            return List.of(new String(input.readAllBytes(), StandardCharsets.UTF_8).split(LINE_BREAK));
        } catch (IOException exception) {
            throw Exceptions.newIllegalStateException(exception, "Unreadable resource {0} of {1}", resource, ModAccess.class.getName());
        }
    }


    private final @NotNull JdkAccessList jdk;
    private final @NotNull Set<@NotNull String> jdkPackages;
    private final @NotNull Set<@NotNull String> enginePackages;

    private ModAccess(@NotNull JdkAccessList jdk, @NotNull List<@NotNull String> enginePackages) {
        this.jdk            = jdk;
        this.jdkPackages    = new HashSet<>();
        this.enginePackages = new HashSet<>();

        for (ModuleReference module : ModuleFinder.ofSystem().findAll()) {
            for (String name : module.descriptor().packages()) {
                this.jdkPackages.add(name.replace('.', '/'));
            }
        }

        for (String name : enginePackages) {
            if (!name.isBlank()) {
                this.enginePackages.add(name.strip().replace('.', '/'));
            }
        }
    }

    /**
     * Checks whether a package belongs to the JDK or to the engine that mods see. Its classes and resources come only from there: a mod
     * jar cannot add to it. Every other name comes only from mods.
     *
     * @param packageName the package with slashes, such as {@code java/util}
     * @return {@code true} if no mod jar may provide a class or resource of it, {@code false} otherwise
     */
    public boolean isReserved(@NotNull String packageName) {
        return packageName.startsWith(JAVA_PREFIX) || this.jdkPackages.contains(packageName) || this.enginePackages.contains(packageName);
    }

    /**
     * Finds why a mod may not name a class.
     *
     * @param type  the class
     * @param table the table the class was found in
     * @return the reason for the mod author, or {@code null} if a mod may name it
     */
    public @Nullable String findRefusal(@NotNull ClassSummary type, @NotNull ClassTable table) {
        return switch (type.getOrigin()) {
            case MOD -> null;
            case JDK -> this.jdk.findRefusal(type);
            case ENGINE -> {
                if (!this.enginePackages.contains(type.getPackageName())) {
                    yield HIDDEN_HINT;
                }

                AccessMark mark = this.findMark(type, table);

                yield mark == null || mark.isOpen() ? null : mark.getReason();
            }
        };
    }

    /**
     * Finds why a mod may not use a member of a class it may name.
     *
     * @param owner  the class that declares the member
     * @param member the member
     * @param table  the table the class was found in
     * @return the reason for the mod author, or {@code null} if a mod may use it
     */
    public @Nullable String findRefusal(@NotNull ClassSummary owner, @NotNull MemberSummary member, @NotNull ClassTable table) {
        AccessMark mark = member.findMark();
        String hint = null;

        if (owner.getOrigin() == ClassSummary.Origin.JDK) {
            hint = this.jdk.findRefusal(owner, member);
        } else if (mark != null && !mark.isOpen()) {
            hint = mark.getReason();
        }

        return hint != null ? hint : this.findDescriptorRefusal(member.getDescriptor(), table);
    }

    /**
     * Finds why a mod may not use a descriptor: the first class in it that a mod may not name.
     *
     * @param descriptor the method or field descriptor
     * @param table      the table that finds the classes
     * @return the reason for the mod author, or {@code null} if a mod may use it
     */
    @Nullable String findDescriptorRefusal(@NotNull String descriptor, @NotNull ClassTable table) {
        for (String name : MemberSummary.findTypes(descriptor)) {
            ClassSummary type = table.find(name);

            if (type == null) {
                continue;
            }

            String hint = this.findRefusal(type, table);

            if (hint != null) {
                return Exceptions.format(DESCRIPTOR_FORMAT, name.replace('/', '.'), hint);
            }
        }

        return null;
    }

    /**
     * Finds the mark that holds for a class of the engine: its own, that of an enclosing class or that of its package.
     *
     * @param type  the class
     * @param table the table that finds the enclosing classes and the package
     * @return the nearest mark, or {@code null} if there is none
     */
    public @Nullable AccessMark findMark(@NotNull ClassSummary type, @NotNull ClassTable table) {
        List<String> names = new ArrayList<>(type.getOuterNames());

        names.addFirst(type.getName());
        names.add(type.getPackageName() + PACKAGE_MARK_CLASS);

        for (String name : names) {
            ClassSummary marked = table.find(name);

            if (marked != null && marked.findMark() != null) {
                return marked.findMark();
            }
        }

        return null;
    }
}
