/**
 * Holds dialog files as an optional data layer over the code-first toolkit. A {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogFormat}
 * (the engine's {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.JsonDialogFormat}, or a game's own format, chosen by a
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogFormatRegistry}) reads a raw file into a
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition}: a tree of
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition}s, each of an open
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKind} (the engine's
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKinds} and a game's own kinds, resolved by a
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKindRegistry}) with the values of the typed
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlProperty}s its kind declares. A
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogBuilder} creates each widget through its kind's
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.WidgetFactory} and sets it up through the widget's code API; widgets know no
 * definition. A kind declares its factory (the engine kinds do), or it is a data-only constant whose factory the client binds at start in a
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.WidgetFactoryRegistry}; factories read the builder's context, for example the client
 * or the game. Behaviour binds to the built widgets by id or name through the layer's
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.LayerController}, as for widgets built in code.
 */
package org.fogofwarlabs.sc4j.engine.client.ui.definition;
