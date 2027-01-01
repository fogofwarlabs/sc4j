// The prelude of ControlScript. It replaces the functions of the object control that have optional arguments and adds control.on; control.d.ts
// declares the object. A host function that returns a promise adds an operation, which the client runs at the start of a frame; the client
// settles the promise when the operation is done.
(function () {
    'use strict';

    const {advance, loadState, freeState, pressButton, releaseButton, pressKey, releaseKey, press, click} = control;
    const {on, addCondition} = sc4j;

    const DEFAULT_PRESS_TICKS = 2;
    const MAXIMUM_TICKS = 0x7FFFFFFF;
    const NO_TIME_LIMIT = 0;

    const readTicks = ticks => {
        if (!Number.isInteger(ticks) || ticks < 1 || ticks > MAXIMUM_TICKS) {
            throw new RangeError("'ticks' must be a whole number of 1 or more.");
        }

        return ticks;
    };

    const readTimeLimit = (name, timeLimit) => {
        if (timeLimit === undefined) {
            return null;
        }

        if (!Number.isFinite(timeLimit) || timeLimit <= 0) {
            throw new RangeError("'" + name + "' must be a number of milliseconds above 0.");
        }

        return timeLimit;
    };

    const readStateId = state => {
        if (!Number.isInteger(state?.id)) {
            throw new TypeError("'state' must be a state that control.saveState returned.");
        }

        return state.id;
    };

    Object.assign(control, {
        advance: async (ticks, options) => {
            const {until, timeLimit, tickTimeLimit} = typeof options === 'function' ? {until: options} : options ?? {};
            const tickCount = readTicks(ticks);
            const timeLimitMillis = readTimeLimit('timeLimit', timeLimit);
            const tickTimeLimitMillis = tickTimeLimit === null ? NO_TIME_LIMIT : readTimeLimit('tickTimeLimit', tickTimeLimit);

            // The condition is added after the arguments are checked. The advance removes it when it ends.
            return await advance(tickCount, until === undefined ? null : addCondition(until), timeLimitMillis,
                                 tickTimeLimitMillis);
        },

        loadState: async state => loadState(readStateId(state)),
        freeState: async state => freeState(readStateId(state)),

        pressButton: async (x, y, {button = 'left', modifiers = []} = {}) => pressButton(x, y, button, modifiers),
        releaseButton: async (x, y, {button = 'left', modifiers = []} = {}) => releaseButton(x, y, button, modifiers),
        pressKey: async (key, {modifiers = []} = {}) => pressKey(key, modifiers),
        releaseKey: async (key, {modifiers = []} = {}) => releaseKey(key, modifiers),
        press: async (key, {modifiers = [], ticks = DEFAULT_PRESS_TICKS} = {}) => press(key, modifiers, readTicks(ticks)),
        click: async (x, y, {button = 'left', modifiers = [], ticks = DEFAULT_PRESS_TICKS} = {}) =>
            click(x, y, button, modifiers, readTicks(ticks)),

        on: on
    });
})();
