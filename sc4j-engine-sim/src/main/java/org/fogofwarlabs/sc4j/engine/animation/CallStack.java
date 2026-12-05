package org.fogofwarlabs.sc4j.engine.animation;

/**
 * Holds the return positions of the calls an animated entity is in: up to {@link #getCapacity()} positions, level {@code 0} the oldest. The
 * engine instructions {@code Call} and {@code Return} push and pop; an instruction with other call semantics, such as a single return
 * position that a new call replaces, combines {@link #clear} and {@link #push}. A change takes effect at once.
 */
public interface CallStack {
    /**
     * @return the number of return positions the stack holds at most
     */
    int getCapacity();

    /**
     * @return the number of return positions on the stack
     */
    int getDepth();

    /**
     * Returns one return position on the stack.
     *
     * @param level the level, {@code 0} (the oldest) up to {@link #getDepth()} minus one
     * @return the return position
     * @throws IndexOutOfBoundsException if the stack holds no position at the level
     */
    int get(int level);


    /**
     * Pushes a return position.
     *
     * @param returnPosition the position a later {@link #pop} returns
     * @throws IllegalStateException if the stack is full
     */
    void push(int returnPosition);

    /**
     * Pops the newest return position.
     *
     * @return the return position
     * @throws IllegalStateException if the stack is empty
     */
    int pop();

    /**
     * Removes every return position.
     */
    void clear();
}
