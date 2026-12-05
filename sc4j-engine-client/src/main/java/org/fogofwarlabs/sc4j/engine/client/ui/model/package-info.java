/**
 * Holds the widget models: the behaviour of the controls without a look, which the engine controls use and a game's own widgets draw in their look.
 * The {@link org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditModel} edits the text of a text input (keys, selection, clipboard operations, undo
 * and redo, limits) in Unicode code points and maps the pointer through {@link org.fogofwarlabs.sc4j.base.text.TextBoundaryUtils}; the
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.model.ListModel} holds a list's items, selection and first shown row with the navigation keys and the
 * wheel; the {@link org.fogofwarlabs.sc4j.engine.client.ui.model.ComboBoxModel} a combo box's items, selection and open list, which takes the next
 * press first; the {@link org.fogofwarlabs.sc4j.engine.client.ui.model.ScrollModel} the value, held part, repeat and thumb drag of a scroll bar or a
 * slider; the {@link org.fogofwarlabs.sc4j.engine.client.ui.model.ViewScrollModel} a view scrolled over taller content in pixels that follows its
 * end; and the {@link org.fogofwarlabs.sc4j.engine.client.ui.model.CheckModel} the state of a check box or an option button. Clipboard operations go
 * through a {@link org.fogofwarlabs.sc4j.engine.client.ui.model.TextClipboard} ({@link org.fogofwarlabs.sc4j.engine.client.ui.model.WindowClipboard}
 * for the window's system clipboard).
 */
package org.fogofwarlabs.sc4j.engine.client.ui.model;
