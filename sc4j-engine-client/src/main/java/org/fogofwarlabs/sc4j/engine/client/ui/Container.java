package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Holds child widgets in drawing order and lays them out with its {@link Layout}, or leaves them at their own bounds without one. A plain
 * container draws nothing itself; its children draw over it, the last one on top, and the last one under the pointer takes a press first.
 */
public class Container extends Widget {
    private final @NotNull List<@NotNull Widget> children;

    private @Nullable Layout layout;

    /**
     * Creates an empty {@link Container} instance without layout.
     */
    public Container() {
        this.children = new ArrayList<>();

        this.layout = null;
    }

    /**
     * @return the child widgets in drawing order, unmodifiable
     */
    public final @NotNull List<@NotNull Widget> getChildren() {
        return Collections.unmodifiableList(this.children);
    }

    /**
     * @return the layout of the children, or {@code null} if they keep their own bounds
     */
    public final @Nullable Layout findLayout() {
        return this.layout;
    }

    /**
     * Sets the layout of the children and lays them out.
     *
     * @param layout the layout, or {@code null} to leave the children at their own bounds
     */
    public final void setLayout(@Nullable Layout layout) {
        this.layout = layout;

        this.arrange();
    }


    /**
     * Adds a child on top of the others and lays the children out.
     *
     * @param child the child, in no container
     * @throws IllegalArgumentException if the child is in a container already or is a layer
     */
    public final void add(@NotNull Widget child) {
        this.add(this.children.size(), child);
    }

    /**
     * Adds a child at a position of the drawing order, under the children from that position on, and lays the children out. When this container
     * is in a layer, the tree the child heads joins it ({@link Widget#onAttached}).
     *
     * @param index the position, {@code 0} for the bottom, the child count for the top
     * @param child the child, in no container
     * @throws IllegalArgumentException  if the child is in a container already or is a layer
     * @throws IndexOutOfBoundsException if the position is outside the drawing order
     */
    public final void add(int index, @NotNull Widget child) {
        UiLayer layer = this.findLayer();

        if (child.findParent() != null || child instanceof UiLayer) {
            throw Exceptions.newIllegalArgumentException("The widget {0} is in a container already or is a layer.", child);
        }

        if (index < 0 || index > this.children.size()) {
            throw Exceptions.newIndexOutOfBoundsException("Invalid child position {0} of {1} children.", index, this.children.size());
        }

        child.setParent(this);
        this.children.add(index, child);

        this.arrange();

        if (layer != null) {
            child.attachTree(layer);
        }
    }

    /**
     * Removes a child; a child that held its layer's hover, press or focus gives it up. When this container is in a layer, the bindings of the
     * tree the child heads end and the tree leaves the layer ({@link Widget#onDetached}).
     *
     * @param child the child
     * @return {@code true} if the widget was a child of this container, {@code false} otherwise
     */
    public final boolean remove(@NotNull Widget child) {
        UiLayer layer = this.findLayer();

        if (!this.children.contains(child)) {
            return false;
        }

        if (layer != null) {
            layer.dropState(child);
        }

        this.children.remove(child);
        child.setParent(null);

        this.arrange();

        if (layer != null) {
            child.detachTree(layer);
        }

        return true;
    }

    /**
     * Removes every child.
     */
    public final void removeAll() {
        while (!this.children.isEmpty()) {
            this.remove(this.children.getLast());
        }
    }

    /**
     * Lays the children out with the layout; without layout nothing moves.
     */
    public final void arrange() {
        Layout current = this.layout;

        if (current != null) {
            current.arrange(this);
        }
    }

    /**
     * Called after the bounds changed: lays the children out.
     */
    @Override
    protected void onBoundsChanged() {
        this.arrange();
    }

    /**
     * Draws the widget itself, without its children. A plain container draws nothing.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
    }

    /**
     * Draws the children of the widget over the widget itself, in drawing order.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param left   the widget's left edge on the canvas
     * @param top    the widget's top edge on the canvas
     * @throws WidgetDrawException if a resource a child draws cannot be read
     */
    @Override
    void drawChildren(@NotNull Canvas canvas, @NotNull Theme theme, float left, float top) {
        List<Widget> current = this.children;

        for (int index = 0; index < current.size(); index++) {
            current.get(index).draw(canvas, theme, left, top);
        }
    }

    /**
     * Tells the container, then its children, that the tree it heads joined a layer. A child that the container's {@link Widget#onAttached}
     * adds hears it when it is added.
     *
     * @param layer the layer the tree joined
     */
    @Override
    final void attachTree(@NotNull UiLayer layer) {
        List<Widget> joined = List.copyOf(this.children);

        this.onAttached(layer);

        for (Widget child : joined) {
            if (child.findParent() == this) {
                child.attachTree(layer);
            }
        }
    }

    /**
     * Tells the children, then the container, that the tree it heads left a layer.
     *
     * @param layer the layer the tree left
     */
    @Override
    final void detachTree(@NotNull UiLayer layer) {
        for (Widget child : List.copyOf(this.children)) {
            child.detachTree(layer);
        }

        this.onDetached(layer);
    }

    /**
     * Called after a widget of the container's tree took the focus of its layer, on every container from the widget's parent up. A plain
     * container does nothing.
     *
     * @param widget the focused widget
     */
    void onDescendantFocused(@NotNull Widget widget) {
    }

    final void replaceChild(@NotNull Widget child, @NotNull Widget replacement) {
        this.children.set(this.children.indexOf(child), replacement);
        replacement.setParent(this);
        child.setParent(null);
    }

    final void moveChildrenTo(@NotNull Container target) {
        for (Widget child : this.children) {
            child.setParent(target);
            target.children.add(child);
        }

        this.children.clear();
    }

    /**
     * Finds the topmost shown widget at a point, depth first from the last child: one that takes every press on it ({@link Widget#isSolid}),
     * and without {@code solid} also an enabled one that takes presses.
     *
     * @param x     the x relative to this container
     * @param y     the y relative to this container
     * @param solid {@code true} to find a solid widget, {@code false} to find a solid or pressable one
     * @return the widget, or {@code null}
     */
    @Nullable Widget findWidgetAt(float x, float y, boolean solid) {
        List<Widget> current = this.children;

        for (int index = current.size() - 1; index >= 0; index--) {
            Widget child = current.get(index);
            float childX = x - child.getX();
            float childY = y - child.getY();

            if (!child.isVisible()) {
                continue;
            }

            if (child instanceof Container container) {
                Widget found = container.findWidgetAt(childX, childY, solid);

                if (found != null) {
                    return found;
                }
            }

            boolean taking = child.isSolid() || !solid && child.isEnabled() && child.isPressable();

            if (taking && child.contains(childX, childY)) {
                return child;
            }
        }

        return null;
    }

    /**
     * Finds the first shown, enabled widget in drawing order that shows an open part over the others and takes a press at a point.
     *
     * @param x the x relative to this container
     * @param y the y relative to this container
     * @return the widget, or {@code null}
     */
    final @Nullable Widget findOverlayAt(float x, float y) {
        for (Widget child : this.children) {
            float childX = x - child.getX();
            float childY = y - child.getY();

            if (!child.isVisible()) {
                continue;
            }

            if (child.isOverlayOpen() && child.isEnabled() && child.isPressable() && child.contains(childX, childY)) {
                return child;
            }

            if (child instanceof Container container) {
                Widget found = container.findOverlayAt(childX, childY);

                if (found != null) {
                    return found;
                }
            }
        }

        return null;
    }

    /**
     * Collects every descendant, depth first in drawing order.
     *
     * @param widgets the list the descendants are added to
     */
    final void collect(@NotNull List<@NotNull Widget> widgets) {
        for (Widget child : this.children) {
            widgets.add(child);

            if (child instanceof Container container) {
                container.collect(widgets);
            }
        }
    }

    final void drawOverlays(@NotNull Canvas canvas, @NotNull Theme theme, float left, float top) {
        for (Widget child : this.children) {
            if (!child.isVisible()) {
                continue;
            }

            float childLeft = left + child.getX();
            float childTop = top + child.getY();

            child.drawOverlay(canvas, theme, childLeft, childTop);

            if (child instanceof Container container) {
                container.drawOverlays(canvas, theme, childLeft, childTop);
            }
        }
    }
}
