package org.fogofwarlabs.sc4j.tools.api;

import org.fogofwarlabs.sc4j.check.ClassSummary;
import org.fogofwarlabs.sc4j.check.ClassTable;
import org.fogofwarlabs.sc4j.check.MemberSummary;
import org.fogofwarlabs.sc4j.check.ModAccess;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.constantpool.LoadableConstantEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.MethodHandleEntry;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Holds which engine method calls which, and which members outside the engine each of them uses: a refused member of the JDK that is not known
 * to be harmless, or a member of a library.
 * <p>
 * The call of an overridable method may end in every method that overrides or implements it. A lambda belongs to the method that creates it,
 * and the static initializer of a class to every method that uses the class.
 */
final class CallGraph {
    private static final @NotNull String INITIALIZER_KEY = "<clinit>()V";
    private static final @NotNull String ANNOTATIONS_PACKAGE = "org/jetbrains/annotations";

    private final @NotNull ModAccess access;
    private final @NotNull ClassTable table;
    private final @NotNull Set<@NotNull String> harmless;

    private final @NotNull Map<@NotNull String, @NotNull ClassSummary> types;
    private final @NotNull Map<@NotNull String, @NotNull EngineMethod> methods;

    /**
     * Creates a {@link CallGraph} instance from the code of the engine.
     *
     * @param access   what mods may name
     * @param table    the table that finds the classes of the JDK, the engine and its libraries
     * @param harmless the packages, types and members of the JDK that reach nothing outside
     * @param classes  the classes of the engine by internal name
     * @param types    the same classes as summaries
     */
    CallGraph(@NotNull ModAccess access, @NotNull ClassTable table, @NotNull Set<@NotNull String> harmless,
              @NotNull Map<@NotNull String, @NotNull ClassModel> classes, @NotNull Map<@NotNull String, @NotNull ClassSummary> types) {
        this.access   = access;
        this.table    = table;
        this.harmless = harmless;

        this.types   = types;
        this.methods = new TreeMap<>();

        types.values().forEach(this::addMethods);
        classes.forEach(this::addCalls);
        types.values().forEach(this::addOverrides);
    }

    /**
     * @return the methods of the engine, sorted by class and name
     */
    @NotNull Collection<@NotNull EngineMethod> getMethods() {
        return this.methods.values();
    }

    private void addMethods(@NotNull ClassSummary type) {
        for (MemberSummary member : type.getMembers().values()) {
            if (member.isMethod()) {
                this.methods.put(type.getName() + "." + member.getKey(), new EngineMethod(type, member));
            }
        }
    }

    private void addCalls(@NotNull String className, @NotNull ClassModel model) {
        for (MethodModel source : model.methods()) {
            CodeModel code = source.code().orElse(null);
            EngineMethod caller = this.methods.get(className + "." + source.methodName().stringValue() + source.methodType().stringValue());

            if (code == null) {
                continue;
            }

            for (CodeElement element : code) {
                switch (element) {
                    case InvokeInstruction call -> this.addCall(caller, call.method());
                    case FieldInstruction use -> this.addCall(caller, use.field());
                    case InvokeDynamicInstruction dynamic -> {
                        for (LoadableConstantEntry argument : dynamic.invokedynamic().bootstrap().arguments()) {
                            if (argument instanceof MethodHandleEntry handle) {
                                this.addCall(caller, handle.reference());
                            }
                        }
                    }
                    default -> {
                        // Other instructions use no member.
                    }
                }
            }
        }
    }

    private void addCall(@NotNull EngineMethod caller, @NotNull MemberRefEntry reference) {
        String ownerName = reference.owner().asInternalName();
        ClassTable.Resolved target = ownerName.startsWith("[") ? null : this.table.resolve(ownerName, reference.name().stringValue(),
                                                                                           reference.type().stringValue());

        if (target == null) {
            return;
        }

        ClassSummary owner = target.getOwner();
        MemberSummary member = target.getMember();

        if (!this.types.containsKey(owner.getName())) {
            if (this.isOutside(owner, member)) {
                caller.addOutsideUse(owner.getName().replace('/', '.') + "." + member.describe());
            }

            return;
        }

        EngineMethod called = this.methods.get(owner.getName() + "." + member.getKey());
        EngineMethod initializer = this.methods.get(owner.getName() + "." + INITIALIZER_KEY);

        if (called != null) {
            called.addCaller(caller);
        }

        if (initializer != null && initializer.getOwner() != caller.getOwner()) {
            initializer.addCaller(caller);
        }
    }

    /**
     * Lets the calls of each method end in the method a class has for it, declared or inherited.
     *
     * @param type the class or interface
     */
    private void addOverrides(@NotNull ClassSummary type) {
        for (ClassSummary supertype : this.table.findSupertypes(type.getName())) {
            for (MemberSummary member : supertype.getMembers().values()) {
                EngineMethod overridden = member.isOverridable() ? this.methods.get(supertype.getName() + "." + member.getKey()) : null;
                EngineMethod implementation = overridden == null ? null : this.findImplementation(type, member);

                if (implementation != null && implementation != overridden) {
                    implementation.addCaller(overridden);
                }
            }
        }
    }

    private @Nullable EngineMethod findImplementation(@NotNull ClassSummary type, @NotNull MemberSummary member) {
        ClassTable.Resolved resolved = this.table.resolve(type.getName(), member.getName(), member.getDescriptor());

        return resolved == null ? null : this.methods.get(resolved.getOwner().getName() + "." + resolved.getMember().getKey());
    }

    private boolean isOutside(@NotNull ClassSummary owner, @NotNull MemberSummary member) {
        if (owner.getOrigin() != ClassSummary.Origin.JDK) {
            return !owner.getPackageName().equals(ANNOTATIONS_PACKAGE);
        }

        return !this.isHarmless(owner, member) &&
               (this.access.findRefusal(owner, this.table) != null || this.access.findRefusal(owner, member, this.table) != null);
    }

    private boolean isHarmless(@NotNull ClassSummary owner, @NotNull MemberSummary member) {
        return this.harmless.contains(owner.getPackageName()) || this.harmless.contains(owner.getName()) ||
               this.harmless.contains(owner.getName() + "#" + member.getName()) || this.harmless.contains(owner.getName() + "#" + member.getKey()) ||
               owner.getOuterNames().stream().anyMatch(this.harmless::contains);
    }
}
