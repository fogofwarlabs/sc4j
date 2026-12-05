/**
 * Holds the engine default HUD of an RTS client: the {@link org.fogofwarlabs.sc4j.engine.client.hud.HudLayer}, one
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayer} with a part per role, placed by a {@link org.fogofwarlabs.sc4j.engine.client.hud.HudLayout}
 * (the engine default {@link org.fogofwarlabs.sc4j.engine.client.hud.StandardHudLayout}, a game's own in its place). The roles are contracts
 * ({@link org.fogofwarlabs.sc4j.engine.client.hud.HudPart}: {@link org.fogofwarlabs.sc4j.engine.client.hud.ResourceDisplay},
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.MinimapDisplay}, {@link org.fogofwarlabs.sc4j.engine.client.hud.SelectionDisplay},
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.CommandDisplay}, {@link org.fogofwarlabs.sc4j.engine.client.hud.QueueDisplay},
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.ReplayControls}, {@link org.fogofwarlabs.sc4j.engine.client.hud.MessageDisplay}) a game fills with
 * widgets of its own, or with parts its own renderer draws over a {@link org.fogofwarlabs.sc4j.engine.client.hud.HudArea} (hit by its
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.HudHitShape}); the engine widgets fill them by default: the
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.ResourceBar}, the {@link org.fogofwarlabs.sc4j.engine.client.hud.ConsolePlate}, the
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.Minimap} ({@link org.fogofwarlabs.sc4j.engine.client.hud.MinimapPings} of
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.MinimapPingKind}s or players, the look of a
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.MinimapStyle}), the
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.SelectionPanel}, a hosted {@link org.fogofwarlabs.sc4j.engine.client.hud.ProductionQueuePanel} or
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.ReplayPanel}, the {@link org.fogofwarlabs.sc4j.engine.client.hud.CommandCard} of
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.CommandButton}s from a {@link org.fogofwarlabs.sc4j.engine.client.hud.CommandCardSource} (the
 * engine default {@link org.fogofwarlabs.sc4j.engine.client.hud.StandardCommandCardSource}, offers by the game's rules, hotkeys from
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys}) and the {@link org.fogofwarlabs.sc4j.engine.client.hud.MessagePanel}; beside them
 * the {@link org.fogofwarlabs.sc4j.engine.client.hud.WaitingDialog} layer. Their look is the theme's
 * {@link org.fogofwarlabs.sc4j.engine.client.hud.HudStyles} keys and the skins of the panels; their pictures come from an
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog} by the {@link org.fogofwarlabs.sc4j.engine.client.hud.HudIcons} kinds, their
 * engine texts from the {@link org.fogofwarlabs.sc4j.engine.client.hud.HudText} catalog in the run's locale
 * ({@link org.fogofwarlabs.sc4j.engine.client.hud.HudTexts}). They read the game through a {@link org.fogofwarlabs.sc4j.engine.client.view.GameView},
 * show the verdicts of the game's rules and issue commands through the {@link org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer}.
 */
package org.fogofwarlabs.sc4j.engine.client.hud;
