package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.manifest.ModJar;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks the classes of a mod before any of them is loaded: every class, method and field they name must be open to mods ({@link ModAccess}).
 * <p>
 * It reads the constant pool of each class file, which holds every name the code can use, whether an instruction uses it or not, and the
 * descriptors of the declared members. Generic signatures and annotations are not read: they reach nothing. One instance checks any number
 * of mods and keeps the engine classes it read. Not thread-safe.
 */
public final class ModChecker {
    /**
     * Creates a {@link ModChecker} instance.
     *
     * @param access what mods may name
     * @param engine a class loader with the class files of the runtime's class path as resources: the parent class loader of the mods in the
     *               runtime, one over the runtime's jars elsewhere. No class is loaded from it.
     * @return the created {@link ModChecker} instance
     */
    public static @NotNull ModChecker create(@NotNull ModAccess access, @NotNull ClassLoader engine) {
        return new ModChecker(access, new ClassTable(engine));
    }


    private final @NotNull ModAccess access;
    private final @NotNull ClassTable engineTable;

    private ModChecker(@NotNull ModAccess access, @NotNull ClassTable engineTable) {
        this.access      = access;
        this.engineTable = engineTable;
    }

    /**
     * Checks one mod. The classes of the required mods are only looked up, not checked.
     *
     * @param mod      the opened mod jar
     * @param required the opened jars of the mods it requires, directly and indirectly, in the order its class loader searches them
     * @return the result, with one problem for each refused class or member and the classes that name it
     * @throws IOException if a jar cannot be read
     */
    public @NotNull ValidationResult check(@NotNull ModJar mod, @NotNull List<@NotNull ModJar> required) throws IOException {
        Map<String, ClassSummary> modClasses = new HashMap<>();
        ValidationResult.Builder problems = new ValidationResult.Builder();

        for (ModJar jar : required) {
            // The check of the required mod itself reports its problems.
            this.readClasses(jar, modClasses, new ValidationResult.Builder());
        }

        List<ClassModel> models = this.readClasses(mod, modClasses, problems);
        ClassCheck check = new ClassCheck(this.access, this.engineTable.withMod(modClasses));

        for (ClassModel model : models) {
            try {
                check.check(model);
            } catch (IllegalArgumentException exception) {
                problems.add(ProblemCode.CODE_UNREADABLE, ClassCheck.toSourceName(model.thisClass().asInternalName()),
                             "The class file is damaged: {0}", exception.getMessage());
            }
        }

        return problems.addAll(check.createResult()).build();
    }

    /**
     * Reads the classes that the class loader of a mod can define. A class of a package that mods cannot add to and a class with another name
     * than its file are left out.
     *
     * @param jar      the opened mod jar
     * @param classes  receives the classes by internal name; the first of a name stays
     * @param problems receives a problem for each class left out
     * @return the parsed classes
     * @throws IOException if the jar cannot be read
     */
    private @NotNull List<@NotNull ClassModel> readClasses(@NotNull ModJar jar, @NotNull Map<@NotNull String, @NotNull ClassSummary> classes,
                                                           @NotNull ValidationResult.Builder problems) throws IOException {
        List<ClassModel> models = new ArrayList<>();

        for (Map.Entry<String, byte[]> classFile : jar.getClassFiles().entrySet()) {
            String name = classFile.getKey();
            String subject = ClassCheck.toSourceName(name);

            if (this.access.isReserved(ClassSummary.getPackageName(name))) {
                problems.add(ProblemCode.ARCHIVE_ENTRY, subject, "The package belongs to Java or the engine. Use a package of your own.");

                continue;
            }

            try {
                ClassModel model = ClassFile.of().parse(classFile.getValue());
                ClassSummary summary = ClassSummary.of(model, ClassSummary.Origin.MOD);

                if (!summary.getName().equals(name)) {
                    problems.add(ProblemCode.CODE_UNREADABLE, subject, "The class file holds the class {0}.", ClassCheck.toSourceName(summary.getName()));

                    continue;
                }

                classes.putIfAbsent(name, summary);
                models.add(model);
            } catch (IllegalArgumentException exception) {
                problems.add(ProblemCode.CODE_UNREADABLE, subject, "It is not a class file of this Java version: {0}", exception.getMessage());
            }
        }

        return models;
    }
}
