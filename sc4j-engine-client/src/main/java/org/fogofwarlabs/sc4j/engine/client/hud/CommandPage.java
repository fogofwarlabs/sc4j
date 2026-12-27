package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;

/**
 * A page of a {@link CommandDisplay}, for example the buildings a worker places: while it is open, the card's {@link CommandCardSource} creates
 * its buttons. A display starts on {@link #ROOT}; an {@link OpenPageAction} opens a page and {@link CommandDisplay#closePage} returns to the root
 * page.
 * <p>
 * Pages compare by identity. A game may extend the class to carry its own data with a page.
 */
public class CommandPage {
    /**
     * The page a display shows while no other page is open.
     */
    public static final @NotNull CommandPage ROOT = new CommandPage();

    /**
     * Creates a {@link CommandPage} instance.
     */
    public CommandPage() {
    }
}
