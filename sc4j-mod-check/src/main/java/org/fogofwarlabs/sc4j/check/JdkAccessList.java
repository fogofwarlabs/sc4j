package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Reads {@code jdk-access.txt}, the part of the JDK that mods may use. What no line opens is refused.
 * <pre>
 * package java.util                        opens the public types of a package
 * package java.net: URI IDN                opens only these types of a package, with their nested types
 * refuse java.util.zip.ZipFile -> text     refuses a type with its nested types
 * refuse java.lang.System: getenv -> text  refuses members by name, or one overload as {@code <init>(String)}
 * only java.lang.ClassLoader: getName      opens only these members of a type, with no names none: the type may only be named
 * instead java.nio.file -> text            says what to use instead of a package that is not open
 * </pre>
 * A member that names a refused type in its descriptor is refused without a line.
 */
final class JdkAccessList {
    private static final @NotNull String PACKAGE = "package";
    private static final @NotNull String REFUSE = "refuse";
    private static final @NotNull String ONLY = "only";
    private static final @NotNull String INSTEAD = "instead";

    private static final @NotNull String COMMENT_START = "#";
    private static final @NotNull String LIST_MARK = ":";
    private static final int PART_COUNT = 3;

    private static final @NotNull String HINT_SEPARATOR = " -> ";
    private static final @NotNull String NO_HINT = "It reaches outside the mod folder.";

    /**
     * Holds one line about members of a type.
     */
    private static final class MemberRule {
        private final boolean only;
        private final @NotNull Set<@NotNull String> members;
        private final @NotNull String hint;

        private MemberRule(boolean only, @NotNull Set<@NotNull String> members, @NotNull String hint) {
            this.only    = only;
            this.members = members;
            this.hint    = hint;
        }

        private boolean names(@NotNull MemberSummary member) {
            return this.members.contains(member.getName()) || this.members.contains(member.describe().replace(" ", ""));
        }
    }

    private static @NotNull IllegalArgumentException newMalformedLineException(@NotNull String line) {
        return Exceptions.newIllegalArgumentException("Malformed line of the JDK access list: {0}", line);
    }


    private final @NotNull Map<@NotNull String, @NotNull Set<@NotNull String>> packages;
    private final @NotNull Map<@NotNull String, @NotNull String> refusedTypes;
    private final @NotNull Map<@NotNull String, @NotNull List<@NotNull MemberRule>> memberRules;
    private final @NotNull Map<@NotNull String, @NotNull String> packageHints;

    /**
     * Creates a {@link JdkAccessList} instance.
     *
     * @param lines the lines of the list; empty lines and lines that start with {@code #} are skipped
     * @throws IllegalArgumentException if a line has another form
     */
    JdkAccessList(@NotNull List<@NotNull String> lines) {
        this.packages     = new HashMap<>();
        this.refusedTypes = new HashMap<>();
        this.memberRules  = new HashMap<>();
        this.packageHints = new HashMap<>();

        for (String line : lines) {
            if (!line.isBlank() && !line.startsWith(COMMENT_START)) {
                this.readLine(line.strip());
            }
        }
    }

    private void readLine(@NotNull String line) {
        int hintStart = line.indexOf(HINT_SEPARATOR);
        String hint = hintStart < 0 ? NO_HINT : line.substring(hintStart + HINT_SEPARATOR.length());
        String[] parts = (hintStart < 0 ? line : line.substring(0, hintStart)).split("\\s+", PART_COUNT);

        if (parts.length < PART_COUNT - 1) {
            throw newMalformedLineException(line);
        }

        String keyword = parts[0];
        boolean listed = parts[1].endsWith(LIST_MARK);
        String subject = (listed ? parts[1].substring(0, parts[1].length() - LIST_MARK.length()) : parts[1]).replace('.', '/');
        Set<String> names = parts.length < PART_COUNT ? Set.of() : Set.of(parts[2].split("\\s+"));

        if (listed ? names.isEmpty() && !keyword.equals(ONLY) : !names.isEmpty() || keyword.equals(ONLY)) {
            throw newMalformedLineException(line);
        }

        switch (keyword) {
            case PACKAGE -> this.packages.put(subject, names);
            case INSTEAD -> this.packageHints.put(subject, hint);
            case ONLY -> this.addMemberRule(subject, new MemberRule(true, names, hint));
            case REFUSE -> {
                if (listed) {
                    this.addMemberRule(subject, new MemberRule(false, names, hint));
                } else {
                    this.refusedTypes.put(subject, hint);
                }
            }
            default -> throw newMalformedLineException(line);
        }
    }

    private void addMemberRule(@NotNull String typeName, @NotNull MemberRule rule) {
        this.memberRules.computeIfAbsent(typeName, name -> new ArrayList<>()).add(rule);
    }

    /**
     * Finds why mods may not name a type.
     *
     * @param type a class of the JDK
     * @return the reason, or {@code null} if mods may name it
     */
    @Nullable String findRefusal(@NotNull ClassSummary type) {
        String packageName = type.getPackageName();
        Set<String> openTypes = this.packages.get(packageName);
        List<String> names = new ArrayList<>(type.getOuterNames());

        names.addFirst(type.getName());

        for (String name : names) {
            String hint = this.refusedTypes.get(name);

            if (hint != null) {
                return hint;
            }
        }

        if (openTypes == null || !openTypes.isEmpty() && !openTypes.contains(names.getLast().substring(packageName.length() + 1))) {
            return this.packageHints.getOrDefault(packageName, NO_HINT);
        }

        return null;
    }

    /**
     * Finds why mods may not use a member of a type they may name. The types of its descriptor are not looked at.
     *
     * @param owner  the class of the JDK that declares the member
     * @param member the member
     * @return the reason, or {@code null} if no line refuses it
     */
    @Nullable String findRefusal(@NotNull ClassSummary owner, @NotNull MemberSummary member) {
        for (MemberRule rule : this.memberRules.getOrDefault(owner.getName(), List.of())) {
            if (rule.only != rule.names(member)) {
                return rule.hint;
            }
        }

        return null;
    }
}
