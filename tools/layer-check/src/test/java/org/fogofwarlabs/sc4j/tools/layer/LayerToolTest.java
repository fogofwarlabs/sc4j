package org.fogofwarlabs.sc4j.tools.layer;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the layer check over a small module of three layers: new, known and gone imports of a higher layer and packages without a layer.
 */
final class LayerToolTest {
    private static final @NotNull String LAYERS = """
                                                  # from the lowest up
                                                  values: math state.snapshot
                                                  
                                                  core: game
                                                  systems: order path
                                                  """;

    private @NotNull Path directory;
    private @NotNull ByteArrayOutputStream output;
    private @NotNull ByteArrayOutputStream errors;

    private void writeSource(@NotNull String name, @NotNull String @NotNull ... imports) throws IOException {
        Path file = this.directory.resolve("sources/org/fogofwarlabs/sc4j/engine").resolve(name + ".java");
        StringBuilder text = new StringBuilder();

        for (String imported : imports) {
            text.append("import ").append(imported).append(";\n");
        }

        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private int run(@NotNull String known) throws IOException {
        Path layersFile = Files.writeString(this.directory.resolve("layers.txt"), LAYERS);
        Path knownFile = Files.writeString(this.directory.resolve("known.txt"), known);

        return this.runWith("--layers", layersFile.toString(), "--known", knownFile.toString(),
                            "--sources", this.directory.resolve("sources").toString());
    }

    private int runWith(@NotNull String @NotNull ... arguments) {
        this.output.reset();
        this.errors.reset();

        return LayerTool.run(arguments, new PrintStream(this.output, true, StandardCharsets.UTF_8),
                             new PrintStream(this.errors, true, StandardCharsets.UTF_8));
    }

    private @NotNull List<@NotNull String> readErrors() {
        return this.errors.toString(StandardCharsets.UTF_8).lines().toList();
    }

    @BeforeEach
    void writeModule(@TempDir @NotNull Path directory) throws IOException {
        this.directory = directory;
        this.output    = new ByteArrayOutputStream();
        this.errors    = new ByteArrayOutputStream();

        this.writeSource("math/Vector", "java.util.List", "org.fogofwarlabs.sc4j.base.log.Logger");
        this.writeSource("math/package-info", "org.fogofwarlabs.sc4j.engine.order.Orders");
        this.writeSource("state/snapshot/Snapshot", "org.fogofwarlabs.sc4j.engine.math.Vector");
        this.writeSource("game/Game", "org.fogofwarlabs.sc4j.engine.math.Vector", "org.fogofwarlabs.sc4j.engine.asset.Pack");
        this.writeSource("order/Orders", "org.fogofwarlabs.sc4j.engine.path.Finder", "static org.fogofwarlabs.sc4j.engine.game.Game.start");
        this.writeSource("path/Finder", "org.fogofwarlabs.sc4j.engine.order.Orders");
    }

    @Test
    void run_should_pass_imports_of_the_own_and_of_lower_layers() throws IOException {
        Assertions.assertEquals(0, this.run(""), this.errors::toString);
        Assertions.assertEquals(List.of(), this.readErrors());
    }

    @Test
    void run_should_name_a_new_import_of_a_higher_layer_and_pass_a_known_one() throws IOException {
        this.writeSource("math/Matrix", "org.fogofwarlabs.sc4j.engine.game.Game.Builder", "static org.fogofwarlabs.sc4j.engine.path.Finder.find",
                         "org.fogofwarlabs.sc4j.engine.order.*");

        Assertions.assertEquals(1, this.run("# known\nmath.Matrix > path.Finder\n"));
        Assertions.assertEquals(List.of("New import of a higher layer: math.Matrix > game.Game", "New import of a higher layer: math.Matrix > order.*"),
                                this.readErrors());
        Assertions.assertEquals(0, this.run("math.Matrix > game.Game\nmath.Matrix > order.*\nmath.Matrix > path.Finder\n"), this.errors::toString);
    }

    @Test
    void run_should_name_a_known_import_that_is_gone() throws IOException {
        Assertions.assertEquals(1, this.run("math.Vector > game.Game\n"));
        Assertions.assertEquals(List.of("Gone from the sources, remove it from known.txt: math.Vector > game.Game"), this.readErrors());
    }

    @Test
    void run_should_name_a_package_without_a_layer() throws IOException {
        this.writeSource("combat/Weapon");
        this.writeSource("combat/Armor");

        Assertions.assertEquals(1, this.run(""));
        Assertions.assertEquals(List.of("The package has no layer: combat"), this.readErrors());
    }

    @Test
    void run_should_refuse_a_wrong_command_line_and_broken_files() throws IOException {
        Path broken = Files.writeString(this.directory.resolve("broken.txt"), "values math");
        Path twice = Files.writeString(this.directory.resolve("twice.txt"), "values: math\ncore: math");
        String known = Files.writeString(this.directory.resolve("known.txt"), "").toString();
        String sources = this.directory.resolve("sources").toString();

        Assertions.assertEquals(2, this.runWith());
        Assertions.assertEquals(2, this.runWith("--layers", broken.toString(), "--known", known, "--sources"));
        Assertions.assertEquals(2, this.runWith("--layers", broken.toString(), "--known", known, "--sources", sources));
        Assertions.assertEquals(2, this.runWith("--layers", twice.toString(), "--known", known, "--sources", sources));
        Assertions.assertEquals(2, this.runWith("--layers", this.directory.resolve("missing.txt").toString(), "--known", known, "--sources", sources));
        Assertions.assertEquals(1, this.readErrors().size());
    }
}
