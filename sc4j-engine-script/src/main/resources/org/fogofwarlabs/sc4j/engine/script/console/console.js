// The prelude of ScriptConsole, which runs before the preludes of the APIs. Defines the global object console, the object sc4j for the preludes
// of the APIs and the functions that Java calls, and replaces the functions that return a promise. The global names with a dot are not
// identifiers and cannot collide with declared names.
(function () {
    'use strict';

    const LONGEST_TEXT = 10000;

    const hideGlobal = (name, value) => Object.defineProperty(globalThis, name, {value: value});

    const {writeLine, reportError} = host.console;
    const {reportListened, createConditionId, getPromiseFunctions} = host.sc4j;

    // Returns the text of a value: a string unchanged, an error with its stack, any other value as JSON, or the result of String() if
    // JSON.stringify throws or returns undefined.
    const describe = value => {
        if (typeof value === 'string') {
            return value;
        }

        try {
            if (value instanceof Error) {
                return value.stack ? `${value}\n${value.stack}` : String(value);
            }

            const text = JSON.stringify(value);

            return text === undefined ? String(value) : text;
        } catch (error) {
            try {
                return String(value);
            } catch (failure) {
                return Object.prototype.toString.call(value);
            }
        }
    };
    const write = (level, values) => writeLine(level, values.map(describe).join(' ').slice(0, LONGEST_TEXT));

    const console = {
        log: (...values) => write('info', values),
        info: (...values) => write('info', values),
        debug: (...values) => write('debug', values),
        warn: (...values) => write('warning', values),
        error: (...values) => write('error', values),
        assert: (condition, ...values) => {
            if (!condition) {
                write('error', ['Assertion failed', ...values]);
            }
        },
        trace: (...values) => write('debug', [...values, `\n${new Error().stack}`])
    };

    Object.defineProperty(globalThis, 'console', {value: console, writable: true, configurable: true});

    const report = error => {
        if (error instanceof Error) {
            reportError(String(error), typeof error.stack === 'string' ? error.stack : null);
        } else {
            reportError(describe(error), null);
        }
    };

    // The listeners by event name. Each registration has its own entry object; a function can be registered more than once.
    const listeners = new Map();
    // True while sc4j.sendEvent calls listeners. Remains true if a limit ends the call in a listener.
    let delivering = false;

    const on = (event, listener) => {
        if (typeof listener !== 'function') {
            throw new TypeError('The listener must be a function.');
        }

        const name = String(event);
        const entry = {listener: listener};

        if (!listeners.has(name)) {
            listeners.set(name, new Set());
        }

        listeners.get(name).add(entry);
        reportListened(name);

        return () => {
            listeners.get(name)?.delete(entry);
        };
    };

    const conditions = new Map();

    const addCondition = condition => {
        if (typeof condition !== 'function') {
            throw new TypeError('The condition must be a function.');
        }

        const id = createConditionId();

        conditions.set(id, condition);

        return id;
    };

    hideGlobal('sc4j', Object.freeze({on: on, addCondition: addCondition}));

    // Calls the listeners of an event and returns the number of listeners that remain registered.
    hideGlobal('sc4j.sendEvent', (event, ...values) => {
        delivering = true;

        for (const entry of [...listeners.get(event) ?? []]) {
            try {
                const result = entry.listener(...values);

                if (result instanceof Promise) {
                    result.then(undefined, report);
                }
            } catch (error) {
                report(error);
            }
        }

        delivering = false;

        return listeners.get(event)?.size ?? 0;
    });
    // Removes the listeners of an event. Returns true if a limit ended the last sc4j.sendEvent in a listener, false if it ended in a pending
    // job.
    hideGlobal('sc4j.removeListeners', event => {
        const stopped = delivering;

        delivering = false;
        listeners.delete(event);

        return stopped;
    });

    hideGlobal('sc4j.testCondition', id => {
        const condition = conditions.get(id);

        if (condition === undefined) {
            throw new Error(`No condition has the id ${id}.`);
        }

        const result = condition();

        if (result instanceof Promise) {
            throw new TypeError('A condition returns a value, not a promise.');
        }

        return Boolean(result);
    });
    hideGlobal('sc4j.removeCondition', id => {
        conditions.delete(id);
    });

    // The resolve and reject functions of the pending promises, by promise id.
    const operations = new Map();

    hideGlobal('sc4j.settle', (id, failed, value) => {
        const operation = operations.get(id);

        operations.delete(id);

        if (failed) {
            operation?.reject(new Error(value));
        } else {
            operation?.resolve(value);
        }
    });

    // Returns a function that starts an operation of the host and returns its promise. An error of the start rejects the promise.
    const createPromiseFunction = start => {
        const promised = (...values) => new Promise((resolve, reject) => {
            operations.set(start(...values), {resolve: resolve, reject: reject});
        });

        return Object.defineProperties(promised, {name: {value: start.name}, length: {value: start.length}});
    };

    for (const path of getPromiseFunctions()) {
        const names = path.split('.');
        const name = names.pop();
        const namespace = names.reduce((outer, inner) => outer[inner], host);

        namespace[name] = createPromiseFunction(namespace[name]);
    }
})();
