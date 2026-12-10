package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.ClientFactory;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormatFactory;
import org.fogofwarlabs.sc4j.engine.mod.HeadlessTask;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.mod.ModTool;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.ResourceType;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Tests the registration of a mod's resource provider (one per mod), options (one schema of each kind), content, formats, tools (only those of
 * the manifest) and how it runs (an own application, or a first scene and a headless runner), only while the registration is open.
 */
final class HostModRegistrationTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "example", "name": {"en": "Example"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "org.example.ExampleMod", "tools": [{"id": "check"}]}
                                                    """.formatted(EngineVersion.CURRENT);

    /**
     * A provider without resources.
     */
    private static final class EmptyProvider implements ResourceProvider {
        @Override
        public <T> @NotNull T load(@NotNull ResourceType<T> type, @NotNull ResourceKey key) throws IOException {
            throw ResourceNotFoundException.create(type, key);
        }
    }

    private static @NotNull HostModRegistration createRegistration() {
        try {
            return new HostModRegistration(ModManifestReader.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)));
        } catch (ManifestException exception) {
            throw Exceptions.newIllegalStateException(exception, "The test manifest is invalid: {0}", exception.getMessage());
        }
    }

    private static @NotNull HeadlessTask createTask(@NotNull String name) {
        return new HeadlessTask() {
            @Override
            public @NotNull String getName() {
                return name;
            }

            @Override
            public void run(@NotNull ModRun run, @NotNull LaunchRequest request) {
                Assertions.fail("the registration runs nothing");
            }
        };
    }


    @Test
    void register_resource_provider_should_accept_one_provider_while_open() {
        HostModRegistration registration = createRegistration();
        ResourceProvider provider = new EmptyProvider();

        Assertions.assertNull(registration.getResourceProvider());

        registration.registerResourceProvider(provider);

        Assertions.assertSame(provider, registration.getResourceProvider());
        Assertions.assertThrows(IllegalStateException.class, () -> registration.registerResourceProvider(new EmptyProvider()));

        HostModRegistration closed = createRegistration();

        closed.close();

        Assertions.assertThrows(IllegalStateException.class, () -> closed.registerResourceProvider(provider));
    }

    @Test
    void register_formats_should_keep_the_registration_order_while_open() {
        HostModRegistration registration = createRegistration();
        GameFileFormatFactory replay = context -> Assertions.fail("the registration creates no format");
        GameFileFormatFactory first = context -> Assertions.fail("the registration creates no format");
        GameFileFormatFactory second = context -> Assertions.fail("the registration creates no format");

        registration.registerReplayFormat(replay);
        registration.registerSaveFormat(first);
        registration.registerSaveFormat(second);
        registration.close();

        Assertions.assertEquals(List.of(replay), registration.getReplayFormats());
        Assertions.assertEquals(List.of(first, second), registration.getSaveFormats());
        Assertions.assertThrows(IllegalStateException.class, () -> registration.registerReplayFormat(replay));
        Assertions.assertThrows(IllegalStateException.class, () -> registration.registerSaveFormat(first));
    }

    @Test
    void register_client_and_tasks_should_take_one_client_and_tasks_of_unique_valid_names() {
        HostModRegistration registration = createRegistration();
        ClientFactory client = started -> Assertions.fail("the registration creates no scene");
        HeadlessTask task = createTask("check-map");

        registration.registerClient(client);
        registration.registerHeadlessTask(task);

        Assertions.assertSame(client, registration.getClient());
        Assertions.assertEquals(Map.of("check-map", task), registration.getTasks());
        Assertions.assertThrows(IllegalStateException.class, () -> registration.registerClient(client));
        Assertions.assertThrows(IllegalStateException.class, () -> registration.registerHeadlessTask(createTask("check-map")));
        Assertions.assertThrows(IllegalArgumentException.class, () -> registration.registerHeadlessTask(createTask("Check map")));

        HostModRegistration closed = createRegistration();

        closed.close();

        Assertions.assertThrows(IllegalStateException.class, () -> closed.registerClient(client));
        Assertions.assertThrows(IllegalStateException.class, () -> closed.registerHeadlessTask(task));
        Assertions.assertThrows(IllegalStateException.class, () -> closed.registerGames(definition -> Assertions.fail("no games")));
    }

    @Test
    void register_tool_should_accept_the_tools_of_the_manifest_once_while_open() {
        HostModRegistration registration = createRegistration();
        ModTool tool = (run, arguments) -> 0;

        Assertions.assertThrows(IllegalArgumentException.class, () -> registration.registerTool("export", tool));

        registration.registerTool("check", tool);

        Assertions.assertSame(tool, registration.getTools().get("check"));
        Assertions.assertThrows(IllegalStateException.class, () -> registration.registerTool("check", tool));

        HostModRegistration closed = createRegistration();

        closed.close();

        Assertions.assertThrows(IllegalStateException.class, () -> closed.registerTool("check", tool));
    }

    @Test
    void register_options_and_launch_options_should_take_one_schema_each_also_when_it_is_empty() {
        HostModRegistration registration = createRegistration();

        registration.registerOptions(SettingsSchema.EMPTY);
        registration.registerLaunchOptions(SettingsSchema.EMPTY, Map.of());

        Assertions.assertSame(SettingsSchema.EMPTY, registration.getOptions());
        Assertions.assertSame(SettingsSchema.EMPTY, registration.getLaunchOptions());
        Assertions.assertThrows(IllegalStateException.class, () -> registration.registerOptions(SettingsSchema.EMPTY));
        Assertions.assertThrows(IllegalStateException.class, () -> registration.registerLaunchOptions(SettingsSchema.EMPTY, Map.of()));
    }

    @Test
    void get_content_should_register_into_the_game_definition_while_open() {
        HostModRegistration registration = createRegistration();
        UnitType worker = registration.getContent().register(new UnitType(ContentId.of("test", "worker")),
                                                             new TypeDefinition.Builder<>(UnitType.KIND).build());

        Assertions.assertSame(worker, registration.buildGameDefinition().getContentDefinition().getTypes(UnitType.KIND).get(0));
        Assertions.assertThrows(IllegalStateException.class, registration::getContent);
    }
}
