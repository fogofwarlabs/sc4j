/**
 * Holds dialog definitions read from files and the builder of their widgets. A
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogFormat} reads a file into a
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition}, a tree of
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition}s of open
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKind}s with typed
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlProperty} values. A
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogBuilder} creates the widgets through each kind's
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.definition.WidgetFactory}.
 */
package org.fogofwarlabs.sc4j.engine.client.ui.definition;
