package org.fogofwarlabs.sc4j.check;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.classfile.*;
import java.lang.classfile.attribute.InnerClassInfo;
import java.lang.classfile.attribute.InnerClassesAttribute;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.reflect.AccessFlag;
import java.util.*;

/**
 * Holds what the check needs of one class file: its name, supertypes, members and mark.
 */
public final class ClassSummary {
    private static final char NESTED_SEPARATOR = '$';
    private static final char PACKAGE_SEPARATOR = '/';

    /**
     * Lists where a class comes from.
     */
    public enum Origin {
        /**
         * The Java runtime.
         */
        JDK,
        /**
         * The engine and its libraries, the class path of the runtime.
         */
        ENGINE,
        /**
         * The checked mod or a mod it requires.
         */
        MOD
    }

    /**
     * Reads a class file without loading the class.
     *
     * @param contents the class file
     * @param origin   where the class comes from
     * @return the created {@link ClassSummary} instance
     * @throws IllegalArgumentException if the contents are not a class file this Java runtime reads
     */
    public static @NotNull ClassSummary read(byte @NotNull [] contents, @NotNull Origin origin) {
        return of(ClassFile.of().parse(contents), origin);
    }

    /**
     * Returns the package of a class name.
     *
     * @param className the internal name
     * @return the package with slashes, empty for a class without a package
     */
    static @NotNull String getPackageName(@NotNull String className) {
        return className.substring(0, Math.max(0, className.lastIndexOf(PACKAGE_SEPARATOR)));
    }

    /**
     * Creates a {@link ClassSummary} instance from a parsed class file.
     *
     * @param model  the parsed class file
     * @param origin where the class comes from
     * @return the created {@link ClassSummary} instance
     */
    static @NotNull ClassSummary of(@NotNull ClassModel model, @NotNull Origin origin) {
        String name = model.thisClass().asInternalName();
        boolean visible = model.flags().has(AccessFlag.PUBLIC);
        List<InnerClassInfo> nestedClasses = model.findAttribute(Attributes.innerClasses()).map(InnerClassesAttribute::classes).orElse(List.of());

        // The access of a nested class is in its InnerClasses entry; the flags of the class file have no protected and no private.
        for (InnerClassInfo nested : nestedClasses) {
            if (nested.innerClass().asInternalName().equals(name)) {
                visible = nested.has(AccessFlag.PUBLIC) || nested.has(AccessFlag.PROTECTED);
            }
        }

        Map<String, MemberSummary> members = new LinkedHashMap<>();

        for (MethodModel method : model.methods()) {
            MemberSummary member = MemberSummary.of(method);

            members.put(member.getKey(), member);
        }

        for (FieldModel field : model.fields()) {
            MemberSummary member = MemberSummary.of(field);

            members.put(member.getKey(), member);
        }

        String superName = model.superclass().map(ClassEntry::asInternalName).orElse(null);
        List<String> interfaceNames = model.interfaces().stream().map(ClassEntry::asInternalName).toList();

        return new ClassSummary(name, origin, visible, model.flags().has(AccessFlag.INTERFACE), superName, interfaceNames, members,
                                AccessMark.find(model));
    }


    private final @NotNull String name;
    private final @NotNull Origin origin;

    private final boolean visible;
    private final boolean isInterface;

    private final @Nullable String superName;
    private final @NotNull List<@NotNull String> interfaceNames;

    private final @NotNull Map<@NotNull String, @NotNull MemberSummary> members;
    private final @Nullable AccessMark mark;

    private ClassSummary(@NotNull String name, @NotNull Origin origin,
                         boolean visible, boolean isInterface,
                         @Nullable String superName, @NotNull List<@NotNull String> interfaceNames,
                         @NotNull Map<@NotNull String, @NotNull MemberSummary> members, @Nullable AccessMark mark) {
        this.name   = name;
        this.origin = origin;

        this.visible     = visible;
        this.isInterface = isInterface;

        this.superName      = superName;
        this.interfaceNames = interfaceNames;

        this.members = Collections.unmodifiableMap(members);
        this.mark    = mark;
    }

    /**
     * @return the internal name, such as {@code java/util/Map$Entry}
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the package with slashes, empty for a class without a package
     */
    public @NotNull String getPackageName() {
        return getPackageName(this.name);
    }

    /**
     * @return where the class comes from
     */
    public @NotNull Origin getOrigin() {
        return this.origin;
    }

    /**
     * @return {@code true} if the class is public, or nested and protected, {@code false} otherwise
     */
    public boolean isVisible() {
        return this.visible;
    }

    /**
     * @return {@code true} if it is an interface, {@code false} otherwise
     */
    public boolean isInterface() {
        return this.isInterface;
    }

    /**
     * @return the internal name of the superclass, or {@code null} for {@link Object}
     */
    public @Nullable String findSuperName() {
        return this.superName;
    }

    /**
     * @return the internal names of the direct interfaces
     */
    public @NotNull List<@NotNull String> getInterfaceNames() {
        return this.interfaceNames;
    }

    /**
     * @return the names of the classes that enclose this one, from the nearest to the outermost, empty for a top level class
     */
    public @NotNull List<@NotNull String> getOuterNames() {
        List<String> names = new ArrayList<>();
        int simpleStart = this.name.lastIndexOf(PACKAGE_SEPARATOR) + 1;

        for (int index = this.name.lastIndexOf(NESTED_SEPARATOR); index > simpleStart; index = this.name.lastIndexOf(NESTED_SEPARATOR, index - 1)) {
            names.add(this.name.substring(0, index));
        }

        return names;
    }

    /**
     * @return the methods and fields the class declares, by {@link MemberSummary#getKey}
     */
    public @NotNull Map<@NotNull String, @NotNull MemberSummary> getMembers() {
        return this.members;
    }

    /**
     * @return the mark on the class itself, or {@code null} if it has none
     */
    public @Nullable AccessMark findMark() {
        return this.mark;
    }
}
