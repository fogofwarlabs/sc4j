/**
 * Holds the engine input to command framework of a local player: the {@link org.fogofwarlabs.sc4j.engine.client.command.Selection} and the
 * {@link org.fogofwarlabs.sc4j.engine.client.command.EditableSelection} that takes the player's requests (the engine default
 * {@link org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection}) and its
 * {@link org.fogofwarlabs.sc4j.engine.client.command.ControlGroups}, the
 * {@link org.fogofwarlabs.sc4j.engine.client.command.SelectionFilter} that chooses selected units by a game's
 * {@link org.fogofwarlabs.sc4j.engine.client.command.SelectionRules} (the engine default
 * {@link org.fogofwarlabs.sc4j.engine.client.command.StandardSelectionRules}), actions that submit commands for the selected units
 * ({@link org.fogofwarlabs.sc4j.engine.client.command.CommandAction}: orders, training, construction, research, rally points and cancels, each
 * refused by the verdict of the game's rules, {@link org.fogofwarlabs.sc4j.engine.action.ActionVerdict}, and offered by
 * {@link org.fogofwarlabs.sc4j.engine.client.command.ProductionOffers}), targets the player points at
 * ({@link org.fogofwarlabs.sc4j.engine.client.command.CommandTarget}, {@link org.fogofwarlabs.sc4j.engine.client.command.TargetPicker}) and
 * the {@link org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer} that turns key bindings and pointer presses into commands (the engine
 * default {@link org.fogofwarlabs.sc4j.engine.client.command.StandardCommandIssuer}, for a {@link org.fogofwarlabs.sc4j.engine.command.CommandSink},
 * with the targeted action waiting in a {@link org.fogofwarlabs.sc4j.engine.client.command.TargetingMode}).
 * <p>
 * The client reaches the simulation only through these commands.
 */
package org.fogofwarlabs.sc4j.engine.client.command;
