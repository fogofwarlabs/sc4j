package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.client.render.BlendMode;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Verifies that {@link ParticleStyleLoader} reads the particle styles of a pack with the values of the style builder, keeps the builder's values
 * for absent fields and names the file and the field of an invalid definition.
 */
final class ParticleStyleLoaderTest {
    private static final @NotNull ResourceKey SPARKS = ResourceKey.of("sparks");
    private static final @NotNull String SPARKS_DEFINITION = """
                                                             {
                                                               "capacity": 24, "burst": 12, "rate": 2.5, "distanceRate": 0.5, "duration": 0.75,
                                                               "shape": {"type": "circle", "radius": 6, "edge": true},
                                                               "life": [0.25, 0.5], "speed": [40, 120], "rise": [-30, 80], "angle": [0, 360],
                                                               "spin": [10, 90], "size": [4, 8], "growth": [0.5, 2],
                                                               "colors": [[0, "#FFF0A0"], [100, "#40102030"]],
                                                               "growthCurve": [[0, 0], [1, 0.5]],
                                                               "forces": [{"type": "acceleration", "accelerationHeight": -200},
                                                                          {"type": "drag", "groundRate": 2, "heightRate": 1}],
                                                               "ceiling": {"largestRise": 48, "fadeShare": 0.25}, "groundKilling": true,
                                                               "sheet": {"image": "sparks.png", "columns": 4, "rows": 2}, "frameCycles": 1,
                                                               "blendMode": "additive", "stretch": 0.125, "drawOrder": 3,
                                                               "deathBursts": [{"style": "embers.json", "count": 2}]
                                                             }
                                                             """;

    /**
     * Reads a shape of a type of its own beside the engine shapes.
     */
    private static final class SpiralLoader extends ParticleStyleLoader {
        private static final @NotNull EmitterShape SPIRAL = (random, particles, index) -> particles.setPosition(index, index, index, 0);

        @Override
        protected @NotNull EmitterShape readShape(@NotNull JsonObjectReader shape) throws IOException {
            return shape.getText("type").equals("spiral") ? SPIRAL : super.readShape(shape);
        }
    }

    private static @NotNull PackAssets openPack(@NotNull Path folder, @NotNull String sparks, @NotNull ParticleStyleLoader loader) throws IOException {
        Path effects = Files.createDirectories(folder.resolve("effects"));

        Files.writeString(folder.resolve("pack.json"), "{\"format\": 1, \"particles\": {\"sparks\": \"effects/sparks.json\"}}", StandardCharsets.UTF_8);
        Files.writeString(effects.resolve("sparks.json"), sparks, StandardCharsets.UTF_8);
        Files.writeString(effects.resolve("embers.json"), "{\"shape\": {\"type\": \"point\", \"arc\": 90}, \"growthCurve\": \"ease_out\"}",
                          StandardCharsets.UTF_8);
        ImageIO.write(new BufferedImage(8, 4, BufferedImage.TYPE_INT_ARGB), "png", effects.resolve("sparks.png").toFile());

        PackAssets pack = PackAssets.open(LocalFolder.of(folder));

        pack.addType(ParticleStyle.RESOURCE_TYPE, ParticleStyleLoader.SECTION, loader);

        return pack;
    }

    private static void assertInvalid(@NotNull Path folder, @NotNull String sparks, @NotNull String location) throws IOException {
        try (PackAssets pack = openPack(folder, sparks, new ParticleStyleLoader())) {
            IOException exception = Assertions.assertThrows(IOException.class, () -> pack.load(ParticleStyle.RESOURCE_TYPE, SPARKS), sparks);

            Assertions.assertTrue(exception.getMessage().startsWith(location + ": "), exception.getMessage());
        }
    }

    @Test
    void load_should_read_every_value_of_a_style(@TempDir @NotNull Path folder) throws IOException {
        try (PackAssets pack = openPack(folder, SPARKS_DEFINITION, new ParticleStyleLoader())) {
            ParticleStyle style = pack.load(ParticleStyle.RESOURCE_TYPE, SPARKS);

            Assertions.assertEquals(List.of(SPARKS), pack.getKeys(ParticleStyle.RESOURCE_TYPE));

            Assertions.assertEquals(24, style.getCapacity());
            Assertions.assertEquals(12, style.getBurst());
            Assertions.assertEquals(2.5f, style.getRate());
            Assertions.assertEquals(0.5f, style.getDistanceRate());
            Assertions.assertEquals(0.75f, style.getDuration());

            CircleShape shape = Assertions.assertInstanceOf(CircleShape.class, style.getShape());

            Assertions.assertEquals(6, shape.getRadius());
            Assertions.assertTrue(shape.isEdge());

            Assertions.assertEquals(0.25f, style.getShortestLife());
            Assertions.assertEquals(0.5f, style.getLongestLife());
            Assertions.assertEquals(40, style.getSlowestSpeed());
            Assertions.assertEquals(120, style.getFastestSpeed());
            Assertions.assertEquals(-30, style.getSlowestRise());
            Assertions.assertEquals(80, style.getFastestRise());
            Assertions.assertEquals(360, style.getLargestAngle());
            Assertions.assertEquals(10, style.getSlowestSpin());
            Assertions.assertEquals(90, style.getFastestSpin());
            Assertions.assertEquals(4, style.getSmallestSize());
            Assertions.assertEquals(8, style.getLargestSize());
            Assertions.assertEquals(0.5f, style.getSmallestGrowth());
            Assertions.assertEquals(2, style.getLargestGrowth());

            Assertions.assertEquals(0xFFF0A0FF, style.getColors().findColor(0));
            Assertions.assertEquals(0x10203040, style.getColors().findColor(1));
            Assertions.assertEquals(0.5f, style.getGrowthCurve().findValue(1));
            Assertions.assertEquals(-200, Assertions.assertInstanceOf(AccelerationForce.class, style.getForces().get(0)).getAccelerationHeight());
            Assertions.assertEquals(2, Assertions.assertInstanceOf(DragForce.class, style.getForces().get(1)).getGroundRate());
            Assertions.assertEquals(48, style.getLargestRise());
            Assertions.assertEquals(0.25f, style.getFadeShare());
            Assertions.assertTrue(style.isGroundKilling());

            Assertions.assertEquals(8, style.getSheet().getFrameCount());
            Assertions.assertEquals(1, style.getFrameCycles());
            Assertions.assertEquals(BlendMode.ADDITIVE, style.getBlendMode());
            Assertions.assertEquals(0.125f, style.getStretch());
            Assertions.assertEquals(3, style.getDrawOrder());

            ParticleStyle.DeathBurst deathBurst = style.getDeathBursts().getFirst();

            Assertions.assertEquals(2, deathBurst.getCount());
            Assertions.assertEquals(90, Assertions.assertInstanceOf(PointShape.class, deathBurst.getStyle().getShape()).getArc());
            Assertions.assertSame(LifeCurve.EASE_OUT, deathBurst.getStyle().getGrowthCurve());
        }
    }

    @Test
    void absent_fields_should_keep_the_values_of_the_builder(@TempDir @NotNull Path folder) throws IOException {
        ParticleStyle plain = new ParticleStyle.Builder().build();

        try (PackAssets pack = openPack(folder, "{}", new ParticleStyleLoader())) {
            ParticleStyle style = pack.load(ParticleStyle.RESOURCE_TYPE, SPARKS);

            Assertions.assertEquals(plain.getCapacity(), style.getCapacity());
            Assertions.assertEquals(plain.getDuration(), style.getDuration());
            Assertions.assertEquals(plain.getLongestLife(), style.getLongestLife());
            Assertions.assertEquals(plain.getSmallestSize(), style.getSmallestSize());
            Assertions.assertSame(plain.getShape(), style.getShape());
            Assertions.assertSame(plain.getColors(), style.getColors());
            Assertions.assertSame(plain.getSheet(), style.getSheet());
            Assertions.assertSame(plain.getBlendMode(), style.getBlendMode());
            Assertions.assertThrows(ResourceNotFoundException.class, () -> pack.load(ParticleStyle.RESOURCE_TYPE, ResourceKey.of("smoke")));
        }
    }

    @Test
    void subclass_should_read_a_shape_of_its_own(@TempDir @NotNull Path folder) throws IOException {
        try (PackAssets pack = openPack(folder, "{\"shape\": {\"type\": \"spiral\"}}", new SpiralLoader())) {
            Assertions.assertSame(SpiralLoader.SPIRAL, pack.load(ParticleStyle.RESOURCE_TYPE, SPARKS).getShape());
        }
    }

    @Test
    void invalid_definitions_should_name_the_file_and_the_field(@TempDir @NotNull Path folder) throws IOException {
        String file = "effects/sparks.json";

        assertInvalid(folder, "{\"life\": [1]}", file + ".life");
        assertInvalid(folder, "{\"life\": [2, 1]}", file);
        assertInvalid(folder, "{\"speed\": [1, \"fast\"]}", file + ".speed[1]");
        assertInvalid(folder, "{\"colors\": [[0, \"red\"]]}", file + ".colors[0][1]");
        assertInvalid(folder, "{\"colors\": [[60, \"#FFFFFF\"], [20, \"#FFFFFF\"]]}", file + ".colors");
        assertInvalid(folder, "{\"growthCurve\": \"bounce\"}", file + ".growthCurve");
        assertInvalid(folder, "{\"growthCurve\": [[2, 0]]}", file + ".growthCurve");
        assertInvalid(folder, "{\"shape\": {\"type\": \"spiral\"}}", file + ".shape.type");
        assertInvalid(folder, "{\"forces\": [{\"type\": \"drag\"}, {\"type\": \"magnet\"}]}", file + ".forces[1].type");
        assertInvalid(folder, "{\"sheet\": {\"image\": \"sparks.png\", \"columns\": 3}}", file + ".sheet");
        assertInvalid(folder, "{\"blendMode\": \"screen\"}", file + ".blendMode");
        assertInvalid(folder, "{\"deathBursts\": [{\"style\": \"sparks.json\", \"count\": 1}]}", file);
    }
}
