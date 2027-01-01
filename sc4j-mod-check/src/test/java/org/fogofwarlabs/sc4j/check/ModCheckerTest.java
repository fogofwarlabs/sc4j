package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.manifest.test.EverydayModScenario;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.constant.*;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * Tests the check of a mod's class files: ordinary code passes, and every direct and indirect way to files, connections, programs, native code,
 * class loading and reflection is refused by the name it has to use.
 */
final class ModCheckerTest {
    private static final @NotNull String CASE_CLASS = "org.example.Case";
    private static final @NotNull String CASE_SOURCE = """
                                                       package org.example;
                                                       
                                                       import java.io.*;
                                                       import java.net.*;
                                                       import java.nio.file.*;
                                                       import java.util.*;
                                                       
                                                       public class Case {
                                                           %s
                                                       }
                                                       """;
    /**
     * A package that mods see, for the engine classes of a test.
     */
    private static final @NotNull String ENGINE_PACKAGE = "org.fogofwarlabs.sc4j.base.file";
    private static final @NotNull String ENGINE_SOURCE = """
                                                         package org.fogofwarlabs.sc4j.base.file;
                                                         
                                                         import org.fogofwarlabs.sc4j.base.permission.*;
                                                         import java.nio.file.Path;
                                                         import java.util.*;
                                                         import java.util.function.*;
                                                         
                                                         public class Engine {
                                                             public static final Path FIELD = Path.of("secret");
                                                             public static Path getPath() { return FIELD; }
                                                             public static String take(Path path) { return "taken"; }
                                                             public static String takeAll(String text, Path... paths) { return text; }
                                                             public static void visit(PathVisitor visitor) { visitor.visit(FIELD); }
                                                             public static List<Path> getPaths() { return List.of(FIELD); }
                                                             public static void consume(Consumer<Path> consumer) { consumer.accept(FIELD); }
                                                             public static String getText() { return "text"; }
                                                             @ClosedToMods("Use getText.") public static String getSecret() { return "secret"; }
                                                             @ClosedToMods("Use getText.") public static final String SECRET = String.valueOf("secret");
                                                             public interface PathVisitor { void visit(Path path); }
                                                             public static class Base {
                                                                 protected Base(Path path) { }
                                                                 protected Base() { }
                                                                 protected String take(Path path) { return "taken"; }
                                                                 @ClosedToMods("Only the engine closes it.") public void close() { }
                                                             }
                                                             @ClosedToMods("Use Base.") public static class Closed {
                                                                 public static class Inner { public static void run() { } }
                                                             }
                                                         }
                                                         """;

    private static @NotNull Stream<@NotNull Arguments> createJdkEscapes() {
        return Stream.of(
                Arguments.of("Object run(String p) throws Exception { return Files.readString(Path.of(p)); }", "java.nio.file.Files"),
                Arguments.of("interface R { byte[] read(Path p) throws IOException; } R reader = Files::readAllBytes;", "java.nio.file.Files"),
                Arguments.of("Object run(String p) throws Exception { return Path.of(p).getFileSystem().provider().newInputStream(null); }",
                             "java.nio.file.spi.FileSystemProvider"),
                Arguments.of("Object run(String p) { return new File(p).length(); }", "java.io.File"),
                Arguments.of("Object run(String p) throws Exception { return new FileInputStream(p); }", "java.io.FileInputStream"),
                Arguments.of("Object run(String p) throws Exception { return new Formatter(p); }", "java.util.Formatter.<init>(String)"),
                Arguments.of("Object run(String p) throws Exception { return new PrintWriter(p); }", "java.io.PrintWriter.<init>(String)"),
                Arguments.of("Object run(String p) throws Exception { return new Scanner(Path.of(p)); }", "java.util.Scanner.<init>(Path)"),
                Arguments.of("Object run(String p) throws Exception { return javax.imageio.ImageIO.createImageInputStream(new File(p)); }",
                             "java.io.File"),
                Arguments.of("Object run(String p) throws Exception { return URI.create(p).toURL().openStream(); }", "java.net.URI.toURL()"),
                Arguments.of("Object run(String p) throws Exception { return new InetSocketAddress(p, 1); }", "java.net.InetSocketAddress"),
                Arguments.of("Object run(String p) throws Exception { return InetAddress.getByName(p); }", "java.net.InetAddress"),
                Arguments.of("Object run(String p) throws Exception { return new Socket(p, 1); }", "java.net.Socket"),
                Arguments.of("Object run(String p) { return java.net.http.HttpClient.newHttpClient(); }", "java.net.http.HttpClient"),
                Arguments.of("Object run(String p) { return Case.class.getResource(p); }", "java.lang.Class.getResource(String)"),
                Arguments.of("Object run(String p) { return Case.class.getClassLoader().getResource(p); }", "java.lang.ClassLoader.getResource(String)"),
                Arguments.of("static class Mine extends Properties { } void run(InputStream i) throws Exception { new Mine().loadFromXML(i); }",
                             "java.util.Properties.loadFromXML(InputStream)"),
                Arguments.of("interface Loader { void loadFromXML(InputStream i) throws IOException; }" +
                             " static class Mine extends Properties implements Loader { }" +
                             " void run(InputStream i) throws Exception { Loader l = new Mine(); l.loadFromXML(i); }",
                             "java.util.Properties.loadFromXML(InputStream)"),
                Arguments.of("static class L extends ClassLoader { Class<?> define(byte[] b) { return defineClass(null, b, 0, b.length); } }",
                             "java.lang.ClassLoader.defineClass(String, byte[], int, int)"),
                Arguments.of("Object run(String p) throws Exception { return Class.forName(p).getMethod(p).invoke(null); }",
                             "java.lang.Class.getMethod(String, Class[])"),
                Arguments.of("Object run(String p) throws Exception { return Class.forName(p); }", "java.lang.Class.forName(String)"),
                Arguments.of("Object run(Class<?> c) throws Exception { return c.getConstructor().newInstance(); }",
                             "java.lang.reflect.Constructor"),
                Arguments.of("Object run() { return java.lang.invoke.MethodHandles.lookup(); }", "java.lang.invoke.MethodHandles.lookup()"),
                Arguments.of("Object run(byte[] b) throws Exception { return new ObjectInputStream(new ByteArrayInputStream(b)).readObject(); }",
                             "java.io.ObjectInputStream.<init>(InputStream)"),
                Arguments.of("Object run(String p) throws Exception { return Runtime.getRuntime().exec(p); }", "java.lang.Runtime.exec(String)"),
                Arguments.of("Object run(String p) throws Exception { return new ProcessBuilder(p).start(); }", "java.lang.ProcessBuilder"),
                Arguments.of("Object run() { return ProcessHandle.allProcesses(); }", "java.lang.ProcessHandle"),
                Arguments.of("void run(String p) { System.load(p); }", "java.lang.System.load(String)"),
                Arguments.of("Object run() { return java.lang.foreign.Linker.nativeLinker(); }", "java.lang.foreign.Linker"),
                Arguments.of("Object run(long a) { return java.lang.foreign.MemorySegment.ofAddress(a); }",
                             "java.lang.foreign.MemorySegment.ofAddress(long)"),
                Arguments.of("void run(String p) { System.setProperty(\"org.lwjgl.librarypath\", p); }",
                             "java.lang.System.setProperty(String, String)"),
                Arguments.of("Object run() { return System.getenv(\"PATH\"); }", "java.lang.System.getenv(String)"),
                Arguments.of("Object run() { return java.util.spi.ToolProvider.findFirst(\"jar\"); }", "java.util.spi.ToolProvider"),
                Arguments.of("Object run(String p) throws Exception { return new java.beans.XMLDecoder(new ByteArrayInputStream(p.getBytes())); }",
                             "java.beans.XMLDecoder"),
                Arguments.of("Object run() throws Exception { return javax.xml.transform.TransformerFactory.newInstance(); }",
                             "javax.xml.transform.TransformerFactory"),
                Arguments.of("Object run() { return java.util.logging.LogManager.getLogManager(); }", "java.util.logging.LogManager"),
                Arguments.of("Object run() { return ServiceLoader.load(java.nio.file.spi.FileSystemProvider.class); }",
                             "java.nio.file.spi.FileSystemProvider"),
                Arguments.of("Object run() { return java.awt.Toolkit.getDefaultToolkit(); }", "java.awt.Toolkit"),
                Arguments.of("Object run() throws Exception { return java.security.KeyStore.getInstance(\"Windows-MY\"); }", "java.security.KeyStore"),
                Arguments.of("Object run() { return java.lang.management.ManagementFactory.getPlatformMBeanServer(); }",
                             "java.lang.management.ManagementFactory"),
                Arguments.of("static class P implements Runnable { Path place; public void run() { } }", "java.nio.file.Path"),
                Arguments.of("abstract static class P implements Path { }", "java.nio.file.Path"),
                Arguments.of("Object run() { return Path[].class; }", "java.nio.file.Path")
        );
    }

    private static @NotNull Stream<@NotNull Arguments> createEngineEscapes() {
        return Stream.of(
                Arguments.of("Object run() { return Engine.FIELD; }", ENGINE_PACKAGE + ".Engine.FIELD"),
                Arguments.of("void run() { Engine.getPath(); }", ENGINE_PACKAGE + ".Engine.getPath()"),
                Arguments.of("Object run() { return Engine.take(null); }", ENGINE_PACKAGE + ".Engine.take(Path)"),
                Arguments.of("Object run() { return Engine.takeAll(\"x\"); }", "java.nio.file.Path"),
                Arguments.of("Object run() { java.util.function.Supplier<?> s = Engine::getPath; return s.get(); }",
                             ENGINE_PACKAGE + ".Engine.getPath()"),
                Arguments.of("void run() { Engine.visit(p -> { }); }", "java.nio.file.Path"),
                Arguments.of("void run() { Engine.consume(p -> System.out.println(p)); }", "java.nio.file.Path"),
                Arguments.of("static class Mine extends Engine.Base { Mine() { super(null); } }",
                             ENGINE_PACKAGE + ".Engine$Base.<init>(Path)"),
                Arguments.of("static class Mine extends Engine.Base { protected String take(Path p) { return \"mine\"; } }", "java.nio.file.Path"),
                Arguments.of("Object run() { return Engine.getSecret(); }", ENGINE_PACKAGE + ".Engine.getSecret()"),
                Arguments.of("Object run() { return Engine.SECRET; }", ENGINE_PACKAGE + ".Engine.SECRET"),
                Arguments.of("static class Mine extends Engine.Base { } void run() { new Mine().close(); }", ENGINE_PACKAGE + ".Engine$Base.close()"),
                Arguments.of("static class Mine extends Engine.Base implements AutoCloseable { }", ENGINE_PACKAGE + ".Engine$Base.close()"),
                Arguments.of("Object run() { return new Engine.Closed(); }", ENGINE_PACKAGE + ".Engine$Closed"),
                Arguments.of("void run() { Engine.Closed.Inner.run(); }", ENGINE_PACKAGE + ".Engine$Closed$Inner"),
                Arguments.of("Object run() { return org.fogofwarlabs.sc4j.install.InstallLayout.USER_DATA_FOLDER.getClass()" +
                             " == null ? null : org.fogofwarlabs.sc4j.install.InstallLayout.of(null); }",
                             "org.fogofwarlabs.sc4j.install.InstallLayout")
        );
    }

    private static @NotNull String createCase(@NotNull String body) {
        return CASE_SOURCE.formatted(body).replace("import java.util.*;", "import java.util.*;\nimport " + ENGINE_PACKAGE + ".*;");
    }

    private static void assertRefused(@NotNull ValidationResult result, @NotNull String subject) {
        for (ValidationProblem problem : result.getProblems()) {
            if (problem.getCode() == ProblemCode.CODE_REFUSED && problem.getSubject().equals(subject)) {
                return;
            }
        }

        Assertions.fail(subject + " is not refused: " + result.describe());
    }


    private @NotNull ModCheckScenario scenario;

    @BeforeEach
    void createScenario(@TempDir @NotNull Path directory) {
        this.scenario = new ModCheckScenario(directory);
    }

    @AfterEach
    void closeScenario() throws IOException {
        this.scenario.close();
    }

    @Test
    void check_should_pass_ordinary_code(@TempDir @NotNull Path directory) throws IOException {
        ValidationResult result = this.scenario.checkJar(EverydayModScenario.createEntries(directory));

        Assertions.assertTrue(result.isValid(), result.describe());
    }

    @ParameterizedTest
    @MethodSource("createJdkEscapes")
    void check_should_refuse_what_reaches_outside_through_the_jdk(@NotNull String body, @NotNull String subject) throws IOException {
        assertRefused(this.scenario.check(Map.of(CASE_CLASS, CASE_SOURCE.formatted(body))), subject);
    }

    @ParameterizedTest
    @MethodSource("createEngineEscapes")
    void check_should_refuse_closed_engine_elements_and_refused_types_in_their_descriptors(@NotNull String body, @NotNull String subject) throws IOException {
        this.scenario.addEngine(Map.of(ENGINE_PACKAGE + ".Engine", ENGINE_SOURCE));

        assertRefused(this.scenario.check(Map.of(CASE_CLASS, createCase(body))), subject);
    }

    @Test
    void check_should_pass_open_engine_elements() throws IOException {
        this.scenario.addEngine(Map.of(ENGINE_PACKAGE + ".Engine", ENGINE_SOURCE));

        ValidationResult result = this.scenario.check(Map.of(CASE_CLASS, createCase("""
                                                                                    static class Mine extends Engine.Base { }
                                                                                    static class Own extends Engine.Base implements AutoCloseable {
                                                                                        @Override public void close() { }
                                                                                    }
                                                                                    Object run() {
                                                                                        return Engine.getText() + Engine.getPaths().size() + new Mine() + new Own();
                                                                                    }
                                                                                    """)));

        Assertions.assertTrue(result.isValid(), result.describe());
    }

    @Test
    void check_should_refuse_a_method_handle_that_only_a_constant_names() throws IOException {
        ClassDesc path = ClassDesc.of("java.nio.file.Path");
        ClassDesc files = ClassDesc.of("java.nio.file.Files");
        ClassDesc bootstraps = ClassDesc.of("java.lang.invoke.ConstantBootstraps");
        MethodTypeDesc invokeType = MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_MethodHandles_Lookup, ConstantDescs.CD_String,
                                                      ConstantDescs.CD_Class, ConstantDescs.CD_MethodHandle, ConstantDescs.CD_Object.arrayType());
        DirectMethodHandleDesc invoke = MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC, bootstraps, "invoke", invokeType);
        DirectMethodHandleDesc read = MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC, files, "readString",
                                                                MethodTypeDesc.of(ConstantDescs.CD_String, path));
        DynamicConstantDesc<?> constant = DynamicConstantDesc.ofNamed(invoke, "text", ConstantDescs.CD_String, read, ConstantDescs.NULL);
        byte[] contents = ClassFile.of().build(ClassDesc.of(CASE_CLASS), builder -> builder.withMethodBody(
                "run", MethodTypeDesc.of(ConstantDescs.CD_Object), ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, code -> code.ldc(constant).areturn()
        ));

        assertRefused(this.scenario.checkJar(Map.of("org/example/Case.class", contents)), "java.nio.file.Files");
    }

    @Test
    void check_should_refuse_an_own_bootstrap_method_that_creates_method_handles() throws IOException {
        ClassDesc own = ClassDesc.of(CASE_CLASS);
        ClassDesc callSite = ClassDesc.of("java.lang.invoke.ConstantCallSite");
        MethodTypeDesc bootstrapType = MethodTypeDesc.of(ConstantDescs.CD_CallSite, ConstantDescs.CD_MethodHandles_Lookup, ConstantDescs.CD_String,
                                                         ConstantDescs.CD_MethodType);
        DirectMethodHandleDesc bootstrap = MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC, own, "bootstrap", bootstrapType);
        MethodTypeDesc runType = MethodTypeDesc.of(ConstantDescs.CD_Object);
        int flags = ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC;
        byte[] contents = ClassFile.of().build(own, builder -> builder.withMethodBody(
                "bootstrap", bootstrapType, flags,
                code -> code.new_(callSite).dup().aload(0).aload(1).aload(2)
                            .invokevirtual(ConstantDescs.CD_MethodHandles_Lookup, "findStatic",
                                           MethodTypeDesc.of(ConstantDescs.CD_MethodHandle, ConstantDescs.CD_String, ConstantDescs.CD_MethodType))
                            .invokespecial(callSite, ConstantDescs.INIT_NAME, MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_MethodHandle))
                            .areturn()
        ).withMethodBody("run", runType, flags, code -> code.invokedynamic(DynamicCallSiteDesc.of(bootstrap, "x", runType)).areturn()));

        assertRefused(this.scenario.checkJar(Map.of("org/example/Case.class", contents)), "java.lang.invoke.ConstantCallSite");
    }

    @Test
    void check_should_look_up_required_mods_without_checking_them() throws IOException {
        this.scenario.addRequired(Map.of("base.Unit", """
                                                      package base;
                                                      
                                                      public class Unit {
                                                          public static String readName() throws Exception {
                                                              return java.nio.file.Files.readString(java.nio.file.Path.of("name"));
                                                          }
                                                      }
                                                      """));

        String use = "class Mine extends base.Unit { } Object run() throws Exception { return base.Unit.readName() + new Mine(); }";
        ValidationResult result = this.scenario.check(Map.of(CASE_CLASS, CASE_SOURCE.formatted(use)));

        Assertions.assertTrue(result.isValid(), result.describe());
    }

    @Test
    void check_should_refuse_a_member_inherited_through_a_required_mod() throws IOException {
        this.scenario.addRequired(Map.of("base.Settings", "package base; public class Settings extends java.util.Properties { }"));

        String body = "void run(InputStream input) throws Exception { new base.Settings().loadFromXML(input); }";

        assertRefused(this.scenario.check(Map.of(CASE_CLASS, CASE_SOURCE.formatted(body))), "java.util.Properties.loadFromXML(InputStream)");
    }

    @Test
    void check_should_report_a_class_in_a_package_of_java_or_the_engine() throws IOException {
        byte[] contents = this.scenario.compile(Map.of("org.example.Case", "package org.example; class Case { }")).get("org/example/Case.class");
        ValidationResult result = this.scenario.checkJar(Map.of("java/util/Case.class", contents, "org/fogofwarlabs/sc4j/base/file/Case.class", contents,
                                                                "org/fogofwarlabs/sc4j/install/Case.class", contents, "org/example/Case.class", contents));

        Assertions.assertEquals(List.of("java.util.Case", "org.fogofwarlabs.sc4j.base.file.Case"),
                                result.getProblems().stream().filter(problem -> problem.getCode() == ProblemCode.ARCHIVE_ENTRY)
                                      .map(ValidationProblem::getSubject).toList());
    }

    @Test
    void check_should_not_take_a_class_file_for_the_class_its_contents_name() throws IOException {
        byte[] fake = ClassFile.of().build(ClassDesc.of("java.nio.file.Files"), builder -> {
        });
        Map<String, byte[]> entries = this.scenario.compile(Map.of(CASE_CLASS, CASE_SOURCE.formatted("void run() throws Exception { Files.delete(null); }")));

        entries.put("org/example/Fake.class", fake);

        ValidationResult result = this.scenario.checkJar(entries);

        assertRefused(result, "java.nio.file.Files");
        Assertions.assertEquals("org.example.Fake", result.getProblems().getFirst().getSubject());
        Assertions.assertEquals(ProblemCode.CODE_UNREADABLE, result.getProblems().getFirst().getCode());

        entries.remove("org/example/Fake.class");
        this.scenario.addRequiredJar(Map.of("org/example/Fake.class", fake, "java/nio/file/Files.class", fake));

        assertRefused(this.scenario.checkJar(entries), "java.nio.file.Files");
    }

    @Test
    void check_should_report_names_that_this_engine_version_does_not_have() throws IOException {
        ClassDesc utils = ClassDesc.of(ENGINE_PACKAGE + ".LocalFile");
        ClassDesc gone = ClassDesc.of(ENGINE_PACKAGE + ".Gone");
        ClassDesc library = ClassDesc.of("com.example.OptionalLibrary");
        MethodTypeDesc type = MethodTypeDesc.of(ConstantDescs.CD_void);
        byte[] contents = ClassFile.of().build(ClassDesc.of(CASE_CLASS), builder -> builder.withMethodBody(
                "run", type, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC,
                code -> code.invokestatic(utils, "gone", type).invokestatic(gone, "run", type).invokestatic(library, "run", type).return_()
        ));
        ValidationResult result = this.scenario.checkJar(Map.of("org/example/Case.class", contents));

        Assertions.assertEquals(List.of(ENGINE_PACKAGE + ".Gone", ENGINE_PACKAGE + ".LocalFile.gone()V"),
                                result.getProblems().stream().map(ValidationProblem::getSubject).toList());
        Assertions.assertEquals(List.of(ProblemCode.CODE_MISSING, ProblemCode.CODE_MISSING),
                                result.getProblems().stream().map(ValidationProblem::getCode).toList());
    }

    @Test
    void check_should_name_the_first_places_of_a_refusal_and_count_the_others() throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();

        for (String name : List.of("A", "B", "C", "D", "E")) {
            sources.put("org.example." + name, "package org.example; class " + name + " { java.nio.file.Path place; }");
        }

        ValidationResult result = this.scenario.check(sources);

        Assertions.assertEquals("code.refused (java.nio.file.Path): Use LocalFile and LocalFolder. In: org.example.A, org.example.B, org.example.C and 2 more",
                                result.describe());
    }

    @Test
    void check_should_report_every_damaged_class_file() throws IOException {
        byte[] contents = this.scenario.compile(Map.of(CASE_CLASS, CASE_SOURCE.formatted("Object run(String text) { return text + 1; }")))
                                       .get("org/example/Case.class");
        TreeSet<Integer> passed = new TreeSet<>();

        for (int length = 0; length < contents.length; length++) {
            if (this.scenario.checkJar(Map.of("org/example/Case.class", Arrays.copyOf(contents, length))).isValid()) {
                passed.add(length);
            }
        }

        Assertions.assertEquals(new TreeSet<>(), passed);

        for (int index = 8; index < contents.length; index++) {
            byte[] changed = contents.clone();

            changed[index] ^= (byte) 0xff;

            // A changed byte may leave a valid class file; the check must end with a result either way.
            Assertions.assertNotNull(this.scenario.checkJar(Map.of("org/example/Case.class", changed)));
        }
    }

    @Test
    void check_should_end_for_classes_that_extend_each_other() throws IOException {
        ClassDesc first = ClassDesc.of("org.example.First");
        ClassDesc second = ClassDesc.of("org.example.Second");
        MethodTypeDesc type = MethodTypeDesc.of(ConstantDescs.CD_void);
        byte[] firstContents = ClassFile.of().build(first, builder -> builder.withSuperclass(second).withMethodBody(
                "run", type, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, code -> code.invokestatic(first, "gone", type).return_()
        ));
        byte[] secondContents = ClassFile.of().build(second, builder -> builder.withSuperclass(first));
        ValidationResult result = this.scenario.checkJar(Map.of("org/example/First.class", firstContents, "org/example/Second.class", secondContents));

        Assertions.assertEquals(List.of("org.example.First.gone()V"), result.getProblems().stream().map(ValidationProblem::getSubject).toList());
    }
}
