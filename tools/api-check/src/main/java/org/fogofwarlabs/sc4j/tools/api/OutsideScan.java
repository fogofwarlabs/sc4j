package org.fogofwarlabs.sc4j.tools.api;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.check.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.classfile.Attributes;
import java.lang.classfile.ClassModel;
import java.lang.constant.MethodTypeDesc;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Finds what the engine leaves open to mods without a decision ({@code @ClosedToMods} or {@code @OpenToMods}): members whose code reaches
 * outside the mod folder, open members that hide a refused type, and closed objects that a cast opens.
 * <p>
 * A method reaches outside if its code uses a refused member of the JDK, a library, or an engine method that reaches outside
 * ({@link CallGraph}); an open mark ends the chain.
 */
final class OutsideScan {
    private static final @NotNull String CLASS_INITIALIZER = "<clinit>";
    private static final @NotNull String VOID_RESULT = ")V";
    /**
     * The names in a descriptor or generic signature: a type parameter, a type variable, an inner class of a generic class and a class, whose
     * internal name is the group.
     */
    private static final @NotNull Pattern SIGNATURE_NAME = Pattern.compile("[\\w$]+:|T[^;]+;|\\.[^;<]+|L([^;<]+)");

    private static @NotNull List<@NotNull String> findClassNames(@NotNull String signature) {
        return SIGNATURE_NAME.matcher(signature).results().map(name -> name.group(1)).filter(Objects::nonNull).toList();
    }


    private final @NotNull ModAccess access;
    private final @NotNull ClassTable table;
    private final @NotNull Set<@NotNull String> harmless;

    private final @NotNull Map<@NotNull String, @NotNull ClassModel> classes;
    private final @NotNull Map<@NotNull String, @NotNull ClassSummary> types;

    /**
     * Creates an {@link OutsideScan} instance.
     *
     * @param access   what mods may name
     * @param table    the table that finds the classes of the JDK, the engine and its libraries
     * @param harmless the packages, types and members of the JDK that reach nothing outside, with slashes and {@code #} before a member
     * @param classes  the classes of all engine modules, also of the closed ones, by internal name
     */
    OutsideScan(@NotNull ModAccess access, @NotNull ClassTable table, @NotNull Set<@NotNull String> harmless,
                @NotNull Map<@NotNull String, @NotNull ClassModel> classes) {
        this.access   = access;
        this.table    = table;
        this.harmless = harmless;

        this.classes = classes;
        this.types   = new TreeMap<>();

        for (String name : classes.keySet()) {
            ClassSummary type = table.find(name);

            if (type == null) {
                throw Exceptions.newIllegalArgumentException("The class {0} is not on the class path.", name);
            }

            this.types.put(name, type);
        }
    }

    /**
     * Finds the members that need a decision. Each problem names one member and the chain to what it reaches; members that only reach outside
     * through a listed one are left out, they follow once it is decided.
     *
     * @return the problems, sorted
     */
    @NotNull List<@NotNull String> findUndecided() {
        CallGraph graph = new CallGraph(this.access, this.table, this.harmless, this.classes, this.types);
        Map<EngineMethod, String> reasons = new HashMap<>();
        Deque<EngineMethod> open = new ArrayDeque<>();
        SortedSet<String> undecided = new TreeSet<>();

        for (EngineMethod method : graph.getMethods()) {
            if (!method.getOutsideUses().isEmpty()) {
                reasons.put(method, method.getOutsideUses().getFirst());
                open.add(method);
            }
        }

        while (!open.isEmpty()) {
            EngineMethod method = open.poll();
            String chain = method.describe() + " <- " + reasons.get(method);

            if (this.isMarkedOpen(method)) {
                continue;
            }

            if (this.isCallable(method)) {
                undecided.add(chain);

                continue;
            }

            for (EngineMethod caller : method.getCallers()) {
                if (reasons.putIfAbsent(caller, chain) == null) {
                    open.add(caller);
                }
            }
        }

        return List.copyOf(undecided);
    }

    /**
     * Finds the open members that hide a refused type: in a generic signature, or by a member of a supertype with wider types that calls a
     * refused member.
     *
     * @return the problems, sorted
     */
    @NotNull List<@NotNull String> findHiddenTypes() {
        SortedSet<String> hidden = new TreeSet<>();

        for (ClassSummary type : this.types.values()) {
            if (!this.isOpenType(type)) {
                continue;
            }

            String place = type.getName().replace('/', '.');
            String signature = this.classes.get(type.getName()).findAttribute(Attributes.signature())
                                           .map(attribute -> attribute.signature().stringValue())
                                           .orElse(null);
            String refused = this.findRefused(signature);

            if (refused != null) {
                hidden.add(place + " has " + refused + " in its generic supertypes");
            }

            for (MemberSummary member : type.getMembers().values()) {
                if (!this.isOpenMember(type, member)) {
                    continue;
                }

                String problem = member.isSynthetic() ? this.describeBridged(type, member) : this.describeHidden(member);

                if (problem != null) {
                    hidden.add(place + "." + member.describe() + problem);
                }
            }
        }

        return List.copyOf(hidden);
    }

    /**
     * Finds the closed classes that a mod gets as an open engine type and could cast to another open type whose methods do something: the check
     * of a mod sees only the open type it names. A class with an open mark on the method is left out.
     *
     * @return the problems, sorted
     */
    @NotNull List<@NotNull String> findCasts() {
        Set<String> handedOut = this.findHandedOut();
        SortedSet<String> casts = new TreeSet<>();

        for (ClassSummary type : this.types.values()) {
            if (!type.isInterface() && !this.isOpenType(type)) {
                this.addCasts(type, handedOut, casts);
            }
        }

        return List.copyOf(casts);
    }

    private void addCasts(@NotNull ClassSummary type, @NotNull Set<@NotNull String> handedOut, @NotNull SortedSet<@NotNull String> casts) {
        Map<String, ClassSummary> others = new LinkedHashMap<>();
        Set<String> known = new LinkedHashSet<>();
        Set<String> effects = new HashSet<>();

        for (ClassSummary supertype : this.table.findSupertypes(type.getName())) {
            others.put(supertype.getName(), supertype);

            if (handedOut.contains(supertype.getName())) {
                known.add(supertype.getName());
            }
        }

        if (known.isEmpty()) {
            return;
        }

        for (String name : known) {
            others.remove(name);
            this.table.findSupertypes(name).forEach(supertype -> others.remove(supertype.getName()));
        }

        for (ClassSummary other : others.values()) {
            MemberSummary effect = this.isOpenType(other) ? this.findEffect(type, other) : null;

            if (effect != null && effects.add(effect.getKey())) {
                casts.add(type.getName().replace('/', '.') + " is handed out as " + known.iterator().next().replace('/', '.') + " and casts to " +
                          other.getName().replace('/', '.') + "." + effect.describe());
            }
        }
    }

    /**
     * Collects the open engine types that a mod gets an object of: from a field or method, or as an argument of a method that a mod implements.
     *
     * @return the internal names of the types
     */
    private @NotNull Set<@NotNull String> findHandedOut() {
        Set<String> handedOut = new HashSet<>();

        for (ClassSummary type : this.types.values()) {
            if (!this.isOpenType(type)) {
                continue;
            }

            for (MemberSummary member : type.getMembers().values()) {
                if (!this.isOpenMember(type, member)) {
                    continue;
                }

                String signature = member.findSignature() != null ? member.findSignature() : member.getDescriptor();

                for (String name : findClassNames(member.isOverridable() ? signature : signature.substring(signature.indexOf(')') + 1))) {
                    ClassSummary named = this.types.get(name);

                    if (named != null && this.isOpenType(named)) {
                        handedOut.add(named.getName());
                    }
                }
            }
        }

        return handedOut;
    }

    /**
     * Finds a method of an open type that does something when it is called: one without code of its own and without a result.
     *
     * @param type  the closed class
     * @param other the open type it can be cast to
     * @return the method, or {@code null} if there is none or the closed class marks each one open
     */
    private @Nullable MemberSummary findEffect(@NotNull ClassSummary type, @NotNull ClassSummary other) {
        for (MemberSummary member : other.getMembers().values()) {
            if (!member.isAbstract() || !member.getDescriptor().endsWith(VOID_RESULT)) {
                continue;
            }

            ClassTable.Resolved implementation = this.table.resolve(type.getName(), member.getName(), member.getDescriptor());
            AccessMark mark = implementation == null ? null : implementation.getMember().findMark();

            if (mark == null || !mark.isOpen()) {
                return member;
            }
        }

        return null;
    }

    /**
     * Describes the refused type in the generic signature of a member.
     *
     * @param member the member
     * @return the end of the problem, or {@code null} if there is none
     */
    private @Nullable String describeHidden(@NotNull MemberSummary member) {
        String refused = this.findRefused(member.findSignature());

        return refused == null ? null : " has " + refused + " in its generic signature";
    }

    /**
     * Describes the refused member that a bridge calls: one with the same name and number of parameters.
     *
     * @param type   the class
     * @param bridge the open synthetic method
     * @return the end of the problem, or {@code null} if it calls no refused member
     */
    private @Nullable String describeBridged(@NotNull ClassSummary type, @NotNull MemberSummary bridge) {
        if (!bridge.isMethod()) {
            return null;
        }

        int parameters = MethodTypeDesc.ofDescriptor(bridge.getDescriptor()).parameterCount();

        for (MemberSummary member : type.getMembers().values()) {
            if (member.isMethod() && !member.isSynthetic() && member.getName().equals(bridge.getName()) &&
                MethodTypeDesc.ofDescriptor(member.getDescriptor()).parameterCount() == parameters &&
                this.access.findRefusal(type, member, this.table) != null) {
                return " hides " + member.describe();
            }
        }

        return null;
    }

    /**
     * Finds the first refused class a generic signature names.
     *
     * @param signature the signature, or {@code null} for a member without one
     * @return the qualified class name, or {@code null} if there is none
     */
    private @Nullable String findRefused(@Nullable String signature) {
        for (String name : signature == null ? List.<String>of() : findClassNames(signature)) {
            ClassSummary type = this.table.find(name);

            if (type != null && this.access.findRefusal(type, this.table) != null) {
                return type.getName().replace('/', '.');
            }
        }

        return null;
    }

    private boolean isVisible(@NotNull ClassSummary type) {
        return type.isVisible() && type.getOuterNames().stream().map(this.table::find).allMatch(outer -> outer != null && outer.isVisible());
    }

    private boolean isOpenType(@NotNull ClassSummary type) {
        return this.isVisible(type) && this.access.findRefusal(type, this.table) == null;
    }

    private boolean isOpenMember(@NotNull ClassSummary type, @NotNull MemberSummary member) {
        return member.isVisible() && this.access.findRefusal(type, member, this.table) == null;
    }

    /**
     * Checks whether a mod may call a method as it is marked now.
     *
     * @param method the method
     * @return {@code true} if a mod may call the method, {@code false} otherwise
     */
    private boolean isCallable(@NotNull EngineMethod method) {
        return !method.getMember().getName().equals(CLASS_INITIALIZER) && this.isOpenType(method.getOwner()) &&
               this.isOpenMember(method.getOwner(), method.getMember());
    }

    private boolean isMarkedOpen(@NotNull EngineMethod method) {
        AccessMark mark = method.getMember().findMark();

        if (mark == null) {
            mark = this.access.findMark(method.getOwner(), this.table);
        }

        return mark != null && mark.isOpen();
    }
}
