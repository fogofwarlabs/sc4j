package org.fogofwarlabs.sc4j.tools.api;

import org.fogofwarlabs.sc4j.check.ClassSummary;
import org.fogofwarlabs.sc4j.check.MemberSummary;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Holds one method of the engine in a {@link CallGraph}: the methods that call it and the members outside the engine that it uses itself.
 */
final class EngineMethod {
    private final @NotNull ClassSummary owner;
    private final @NotNull MemberSummary member;

    private final @NotNull Set<@NotNull EngineMethod> callers;
    private final @NotNull List<@NotNull String> outsideUses;

    /**
     * Creates an {@link EngineMethod} instance without callers and uses.
     *
     * @param owner  the class that declares the method
     * @param member the method
     */
    EngineMethod(@NotNull ClassSummary owner, @NotNull MemberSummary member) {
        this.owner  = owner;
        this.member = member;

        this.callers     = new LinkedHashSet<>();
        this.outsideUses = new ArrayList<>();
    }

    /**
     * Adds a method that calls this one, or whose call may end here.
     *
     * @param caller the method
     */
    void addCaller(@NotNull EngineMethod caller) {
        this.callers.add(caller);
    }

    /**
     * Adds a member outside the engine that the code of this method uses.
     *
     * @param use the member as the problems name it
     */
    void addOutsideUse(@NotNull String use) {
        this.outsideUses.add(use);
    }

    /**
     * Describes the method, such as {@code org.example.Window.close()}.
     *
     * @return the qualified class name, the method name and the parameters
     */
    @NotNull String describe() {
        return this.owner.getName().replace('/', '.') + "." + this.member.describe();
    }

    /**
     * @return the class that declares the method
     */
    @NotNull ClassSummary getOwner() {
        return this.owner;
    }

    /**
     * @return the method
     */
    @NotNull MemberSummary getMember() {
        return this.member;
    }

    /**
     * @return the methods whose call may end here, in the order they were added
     */
    @NotNull Set<@NotNull EngineMethod> getCallers() {
        return this.callers;
    }

    /**
     * @return the members outside the engine that the code uses, in the order of the code
     */
    @NotNull List<@NotNull String> getOutsideUses() {
        return this.outsideUses;
    }
}
