package org.fogofwarlabs.sc4j.exampleclient.client;

import org.fogofwarlabs.sc4j.engine.app.scene.ClientLook;
import org.fogofwarlabs.sc4j.engine.app.scene.GameWorld;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardLook;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.jetbrains.annotations.NotNull;

/**
 * Holds how the example's scenes and the engine scenes it shows look: the font of the engine default look ({@link StandardLook}) and the world
 * of a game screen drawn as shapes ({@link ExampleWorld}).
 */
public final class ExampleLook implements ClientLook {
    private final @NotNull StandardLook standard;

    /**
     * Creates an {@link ExampleLook} instance.
     */
    public ExampleLook() {
        this.standard = new StandardLook();
    }

    /**
     * @return the font of the menus and the HUD texts
     */
    @Override
    public @NotNull Font getFont() {
        return this.standard.getFont();
    }

    /**
     * Creates how a game screen shows a game's world.
     *
     * @param canvas the canvas the world draws on
     * @param view   the view of the shown game
     * @return the created {@link ExampleWorld} instance, closed by the screen
     */
    @Override
    public @NotNull GameWorld createWorld(@NotNull Canvas canvas, @NotNull GameView view) {
        return new ExampleWorld(canvas, view);
    }

    /**
     * Disposes resources: releases the font and the pictures of the look.
     */
    @Override
    public void close() {
        this.standard.close();
    }
}
