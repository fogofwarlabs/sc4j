package org.fogofwarlabs.sc4j.example.client;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.scene.ClientLook;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardClientFactory;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardLook;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.example.content.ExampleContent;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Creates the look of the example on the engine default client: the example's {@link ExampleLook} with the example's names
 * ({@link ExampleNames}), the keys of its train and build buttons, its team colours, its menu music and its pause button.
 */
public final class ExampleLookFactory implements StandardClientFactory.LookFactory {
    /**
     * The team colours by colour index, packed {@code 0xRRGGBB}: blue and red for the two playing slots of the built-in map, grey for its
     * neutral slot.
     */
    public static final @NotNull List<@NotNull Integer> TEAM_COLORS = List.of(0x2F6FD0, 0xC8442E, 0x8C8C8C);

    /**
     * The keys of the train and build buttons by unit type content name: the characters the keys type, so they follow the player's keyboard
     * layout.
     */
    private static final @NotNull Map<@NotNull String, @NotNull Character> UNIT_HOTKEYS = Map.ofEntries(
            Map.entry("north-worker", 'w'), Map.entry("north-hall", 'l'), Map.entry("north-house", 'o'), Map.entry("north-barracks", 'b'),
            Map.entry("north-soldier", 's'), Map.entry("north-archer", 'a'),
            Map.entry("south-worker", 'w'), Map.entry("south-hall", 'l'), Map.entry("south-house", 'o'), Map.entry("south-barracks", 'b'),
            Map.entry("south-soldier", 's'), Map.entry("south-slinger", 'l')
    );

    private final @NotNull ExampleContent content;

    /**
     * Creates an {@link ExampleLookFactory} instance.
     *
     * @param content the example's content
     */
    public ExampleLookFactory(@NotNull ExampleContent content) {
        this.content = content;
    }

    /**
     * Creates the look of the default scenes.
     *
     * @param client the client the scenes run on
     * @return the created {@link ClientLook} instance, closed with the shared services of the scenes
     */
    @Override
    public @NotNull ClientLook createLook(@NotNull SceneClient client) {
        Locale locale = client.getRun().getContext().getLocale();

        StandardLook.Builder builder = new StandardLook.Builder().setNames(new ExampleNames(this.content, locale))
                                                                 .setHotkeys(this::createHotkeys)
                                                                 .setTeamColors(TEAM_COLORS);

        return new ExampleLook(builder, this.content.getOrders().getPauseCommand(), client.getMusic(), this.content.getPack());
    }

    /**
     * Creates the hotkeys of a command card: the key of each unit type's train or build button and the rally key.
     *
     * @return the created {@link CommandHotkeys} instance
     */
    public @NotNull CommandHotkeys createHotkeys() {
        CommandHotkeys hotkeys = new CommandHotkeys();

        for (UnitType type : this.content.getUnitTypes()) {
            Character character = UNIT_HOTKEYS.get(type.getId().getName());

            hotkeys.setHotkey(type, character != null ? Hotkey.ofCharacter(character, 0) : null);
        }

        hotkeys.setRallyHotkey(Hotkey.of(Key.R));

        return hotkeys;
    }
}
