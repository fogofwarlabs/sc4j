package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.constantpool.*;
import java.util.*;

/**
 * Checks the names in the classes of one mod against {@link ModAccess} and collects what is refused.
 */
final class ClassCheck {
    private static final @NotNull String ARRAY_START = "[";
    private static final int SHOWN_PLACES = 3;

    /**
     * Holds one refused class or member with the classes of the mod that name it.
     */
    private static final class Refusal {
        private final @NotNull ProblemCode code;
        private final @NotNull String hint;
        private final @NotNull SortedSet<@NotNull String> places;

        private Refusal(@NotNull ProblemCode code, @NotNull String hint) {
            this.code   = code;
            this.hint   = hint;
            this.places = new TreeSet<>();
        }

        private @NotNull String describePlaces() {
            List<String> shown = this.places.stream().limit(SHOWN_PLACES).toList();
            int hidden = this.places.size() - shown.size();

            return String.join(", ", shown) + (hidden == 0 ? "" : " and " + hidden + " more");
        }
    }

    /**
     * Returns a class name as in Java source.
     *
     * @param className the internal name
     * @return the name with dots between the packages
     */
    static @NotNull String toSourceName(@NotNull String className) {
        return className.replace('/', '.');
    }


    private final @NotNull ModAccess access;
    private final @NotNull ClassTable table;

    private final @NotNull SortedMap<@NotNull String, @NotNull Refusal> refusals;

    /**
     * Creates a {@link ClassCheck} instance.
     *
     * @param access what mods may name
     * @param table  the table of the mod
     */
    ClassCheck(@NotNull ModAccess access, @NotNull ClassTable table) {
        this.access = access;
        this.table  = table;

        this.refusals = new TreeMap<>();
    }

    /**
     * Checks one class of the mod.
     *
     * @param model the parsed class file
     * @throws IllegalArgumentException if the class file is damaged
     */
    void check(@NotNull ClassModel model) {
        String place = model.thisClass().asInternalName();

        for (PoolEntry entry : model.constantPool()) {
            switch (entry) {
                case ClassEntry type -> this.checkClassName(type.asInternalName(), place);
                case MemberRefEntry member -> this.checkReference(member, place);
                case MethodTypeEntry type -> this.checkDescriptor(type.descriptor().stringValue(), place);
                case DynamicConstantPoolEntry dynamic -> this.checkDescriptor(dynamic.type().stringValue(), place);
                default -> {
                }
            }
        }

        for (MethodModel method : model.methods()) {
            this.checkDescriptor(method.methodType().stringValue(), place);
        }

        for (FieldModel field : model.fields()) {
            this.checkDescriptor(field.fieldType().stringValue(), place);
        }

        this.checkInheritedMethods(place);
    }

    /**
     * Creates the result of the classes checked so far.
     *
     * @return the result, with the refused classes and members in alphabetical order
     */
    @NotNull ValidationResult createResult() {
        ValidationResult.Builder problems = new ValidationResult.Builder();

        this.refusals.forEach((subject, refusal) -> problems.add(refusal.code, subject, "{0} In: {1}", refusal.hint, refusal.describePlaces()));

        return problems.build();
    }

    private void checkDescriptor(@NotNull String descriptor, @NotNull String place) {
        for (String className : MemberSummary.findTypes(descriptor)) {
            this.checkClassName(className, place);
        }
    }

    private void checkClassName(@NotNull String className, @NotNull String place) {
        if (className.startsWith(ARRAY_START)) {
            this.checkDescriptor(className, place);

            return;
        }

        ClassSummary type = this.table.find(className);

        if (type != null) {
            this.addRefusal(className, ProblemCode.CODE_REFUSED, this.access.findRefusal(type, this.table), place);
        } else if (this.access.isReserved(ClassSummary.getPackageName(className))) {
            this.addRefusal(className, ProblemCode.CODE_MISSING, "This engine version does not have it.", place);
        }

        // Any other name that is not found cannot be loaded, such as an optional part of a library, and is no problem.
    }

    private void checkReference(@NotNull MemberRefEntry reference, @NotNull String place) {
        String ownerName = reference.owner().asInternalName();

        // An array has only clone and the methods of Object, and an owner that is not found is reported by its own entry.
        if (ownerName.startsWith(ARRAY_START) || this.table.find(ownerName) == null) {
            return;
        }

        String name = reference.name().stringValue();
        String descriptor = reference.type().stringValue();
        ClassTable.Resolved resolved = this.table.resolve(ownerName, name, descriptor);

        if (resolved != null) {
            this.checkMember(resolved, place);
        } else if (this.isComplete(ownerName)) {
            this.addRefusal(ownerName + "." + name + descriptor, ProblemCode.CODE_MISSING, "The class does not have it.", place);
        }
    }

    private void checkMember(@NotNull ClassTable.Resolved resolved, @NotNull String place) {
        ClassSummary owner = resolved.getOwner();

        if (owner.getOrigin() == ClassSummary.Origin.MOD) {
            return;
        }

        String hint = this.access.findRefusal(owner, this.table);

        if (hint != null) {
            this.addRefusal(owner.getName(), ProblemCode.CODE_REFUSED, hint, place);

            return;
        }

        this.addRefusal(owner.getName() + "." + resolved.getMember().describe(), ProblemCode.CODE_REFUSED,
                        this.access.findRefusal(owner, resolved.getMember(), this.table), place);
    }

    /**
     * Checks the methods that a class of the mod inherits from the JDK or the engine and that an interface it adds declares too: a call through
     * the interface names only the interface and runs the inherited method.
     *
     * @param className the class of the mod
     */
    private void checkInheritedMethods(@NotNull String className) {
        Set<String> inheritedInterfaces = new HashSet<>();

        for (ClassSummary supertype : this.table.findSupertypes(className)) {
            if (supertype.getOrigin() != ClassSummary.Origin.MOD && !supertype.isInterface()) {
                this.table.findSupertypes(supertype.getName()).forEach(inherited -> inheritedInterfaces.add(inherited.getName()));
            }
        }

        for (ClassSummary supertype : this.table.findSupertypes(className)) {
            if (!supertype.isInterface() || inheritedInterfaces.contains(supertype.getName())) {
                continue;
            }

            for (MemberSummary method : supertype.getMembers().values()) {
                ClassTable.Resolved resolved = method.isOverridable() ? this.table.resolve(className, method.getName(), method.getDescriptor()) : null;

                if (resolved != null && !resolved.getOwner().isInterface()) {
                    this.checkMember(resolved, className);
                }
            }
        }
    }

    /**
     * Checks whether every supertype of a class is known, so that a member that was not found does not exist.
     */
    private boolean isComplete(@NotNull String className) {
        ClassSummary type = this.table.find(className);

        if (type == null || !this.hasKnownSupertypes(type)) {
            return false;
        }

        return this.table.findSupertypes(className).stream().allMatch(this::hasKnownSupertypes);
    }

    private boolean hasKnownSupertypes(@NotNull ClassSummary type) {
        if (type.findSuperName() != null && this.table.find(type.findSuperName()) == null) {
            return false;
        }

        return type.getInterfaceNames().stream().noneMatch(name -> this.table.find(name) == null);
    }

    private void addRefusal(@NotNull String subject, @NotNull ProblemCode code, @Nullable String hint, @NotNull String place) {
        if (hint != null) {
            this.refusals.computeIfAbsent(toSourceName(subject), name -> new Refusal(code, hint)).places.add(toSourceName(place));
        }
    }
}
