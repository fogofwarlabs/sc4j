// The helpers of ScriptDebugger, evaluated as sloppy global code in a debuggable machine; the result is a function that receives the intrinsic
// eval and the global object and returns the helper object, which only the debugger holds.
//
// A description of a value is a plain object: type (undefined, null, boolean, number, bigint, string, symbol, object or function), the value
// of a boolean, number or string, and for the other kinds a description text, and for an object or function its class name, its subtype (array,
// error, regexp, map, set, weakmap, weakset, typedarray, arraybuffer, dataview, promise, generator, or none) and its length or size (-1 for
// none). Describing a value reads only own data properties and the intrinsic getters of the built-in kinds; it calls no getter of the value,
// apart from the traps of a proxy. The helpers use the built-in functions as they were when the helper object was created, so that later
// changes of the prototypes by a script do not affect them.
//
// Calls that run code (evaluateGlobal, evaluateConsole, evaluateFrame, callFunction) return [true, result] or [false, thrown value]; an error
// that no catch stops passes through. The code runs in functions compiled as global code, so that only its scopes and the global object
// give its names.
(function (directEval, globalObject) {
    var reflectApply = Reflect.apply;
    var ownKeys = Reflect.ownKeys;
    var getPrototypeOf = Object.getPrototypeOf;
    var getOwnPropertyDescriptor = Object.getOwnPropertyDescriptor;
    var defineProperty = Object.defineProperty;
    var createObject = Object.create;
    var hasOwn = Object.hasOwn;
    var isSameValue = Object.is;
    var isArray = Array.isArray;
    var arraySlice = Array.prototype.slice;
    var arrayIndexOf = Array.prototype.indexOf;
    var stringSlice = String.prototype.slice;
    var functionToString = Function.prototype.toString;
    var symbolToString = Symbol.prototype.toString;
    var toStringTag = Symbol.toStringTag;
    var bigIntToString = BigInt.prototype.toString;
    var isError = Error.isError;
    var errorStack = getOwnPropertyDescriptor(Error.prototype, 'stack');
    var errorStackGetter = errorStack !== undefined && typeof errorStack.get === 'function' ? errorStack.get : undefined;
    var regExpPrototype = RegExp.prototype;
    var regExpSource = getOwnPropertyDescriptor(regExpPrototype, 'source').get;
    // The flags of a regular expression in the order of its text, each with the intrinsic getter that reads it.
    var regExpFlags = [['d', getOwnPropertyDescriptor(regExpPrototype, 'hasIndices').get],
        ['g', getOwnPropertyDescriptor(regExpPrototype, 'global').get],
        ['i', getOwnPropertyDescriptor(regExpPrototype, 'ignoreCase').get],
        ['m', getOwnPropertyDescriptor(regExpPrototype, 'multiline').get],
        ['s', getOwnPropertyDescriptor(regExpPrototype, 'dotAll').get],
        ['u', getOwnPropertyDescriptor(regExpPrototype, 'unicode').get],
        ['v', getOwnPropertyDescriptor(regExpPrototype, 'unicodeSets').get],
        ['y', getOwnPropertyDescriptor(regExpPrototype, 'sticky').get]];
    var generatorNext = getPrototypeOf(function* () {
    }).prototype.next;
    var ProxyType = Proxy;
    var WeakMapType = WeakMap;
    var weakMapGet = WeakMap.prototype.get;
    var weakMapSet = WeakMap.prototype.set;
    var ErrorType = Error;
    var ReferenceErrorType = ReferenceError;
    var TypeErrorType = TypeError;
    var mapSize = getOwnPropertyDescriptor(Map.prototype, 'size').get;
    var setSize = getOwnPropertyDescriptor(Set.prototype, 'size').get;
    var weakMapHas = WeakMap.prototype.has;
    var weakSetHas = WeakSet.prototype.has;
    var typedArrayLength = getOwnPropertyDescriptor(getPrototypeOf(Int8Array.prototype), 'length').get;
    var arrayBufferLength = getOwnPropertyDescriptor(ArrayBuffer.prototype, 'byteLength').get;
    var dataViewLength = getOwnPropertyDescriptor(DataView.prototype, 'byteLength').get;
    var consoles = new WeakMapType();

    // Calls an intrinsic getter or method that checks the kind of its this value; returns undefined when the value is of another kind.
    function tryCall(target, value, argumentList) {
        try {
            return reflectApply(target, value, argumentList);
        } catch (ignored) {
            return undefined;
        }
    }

    // Defines a data property that is writable, enumerable and configurable, without calling a setter.
    function defineData(object, key, value) {
        var descriptor = createObject(null);

        descriptor.value = value;
        descriptor.writable = true;
        descriptor.enumerable = true;
        descriptor.configurable = true;
        defineProperty(object, key, descriptor);
    }

    // Adds an element at the end of an array, without calling a setter.
    function append(list, value) {
        defineData(list, list.length, value);
    }

    // Returns whether a property descriptor describes a data property.
    function isDataDescriptor(descriptor) {
        return hasOwn(descriptor, 'value');
    }

    // Reads an own data property, undefined for none or an accessor.
    function readOwnData(object, key) {
        var descriptor = tryCall(getOwnPropertyDescriptor, undefined, [object, key]);

        return descriptor !== undefined && isDataDescriptor(descriptor) ? descriptor.value : undefined;
    }

    // Reads a data property of an object or its prototypes, undefined for none or an accessor.
    function readData(object, key) {
        for (var current = object; current !== null && current !== undefined; current = tryCall(getPrototypeOf, undefined, [current])) {
            var descriptor = tryCall(getOwnPropertyDescriptor, undefined, [current, key]);

            if (descriptor !== undefined) {
                return isDataDescriptor(descriptor) ? descriptor.value : undefined;
            }
        }

        return undefined;
    }

    function findClassName(value) {
        var prototype = tryCall(getPrototypeOf, undefined, [value]);
        var constructor = prototype !== null && prototype !== undefined ? readOwnData(prototype, 'constructor') : undefined;
        var name = typeof constructor === 'function' ? readOwnData(constructor, 'name') : undefined;

        return typeof name === 'string' && name !== '' ? name : 'Object';
    }

    function findSubtype(value) {
        if (isArray(value)) {
            return 'array';
        }

        if (tryCall(mapSize, value, []) !== undefined) {
            return 'map';
        }

        if (tryCall(setSize, value, []) !== undefined) {
            return 'set';
        }

        if (tryCall(typedArrayLength, value, []) !== undefined) {
            return 'typedarray';
        }

        if (tryCall(arrayBufferLength, value, []) !== undefined) {
            return 'arraybuffer';
        }

        if (tryCall(dataViewLength, value, []) !== undefined) {
            return 'dataview';
        }

        if (tryCall(weakMapHas, value, [value]) !== undefined) {
            return 'weakmap';
        }

        if (tryCall(weakSetHas, value, [value]) !== undefined) {
            return 'weakset';
        }

        if (tryCall(isError, undefined, [value]) === true) {
            return 'error';
        }

        if (value !== regExpPrototype && tryCall(regExpSource, value, []) !== undefined) {
            return 'regexp';
        }

        var tag = readData(value, toStringTag);

        if (tag === 'Promise') {
            return 'promise';
        }

        if (tag === 'Generator') {
            return 'generator';
        }

        return '';
    }

    function findLength(value, subtype) {
        switch (subtype) {
            case 'array':
                return readOwnData(value, 'length');
            case 'map':
                return tryCall(mapSize, value, []);
            case 'set':
                return tryCall(setSize, value, []);
            case 'typedarray':
                return tryCall(typedArrayLength, value, []);
            case 'arraybuffer':
                return tryCall(arrayBufferLength, value, []);
            case 'dataview':
                return tryCall(dataViewLength, value, []);
            default:
                return -1;
        }
    }

    function describeError(value, className) {
        var name = readData(value, 'name');
        var message = readData(value, 'message');
        var stack = readOwnData(value, 'stack');

        if (stack === undefined && errorStackGetter !== undefined) {
            stack = tryCall(errorStackGetter, value, []);
        }

        var text = typeof name === 'string' ? name : className;

        if (typeof message === 'string' && message !== '') {
            text += ': ' + message;
        }

        if (typeof stack !== 'string' || stack === '') {
            return text;
        }

        return text + '\n' + (stack[stack.length - 1] === '\n' ? reflectApply(stringSlice, stack, [0, -1]) : stack);
    }

    // Describes a regular expression as its text, from the intrinsic getters of its source and flags.
    function describeRegExp(value, className) {
        var source = tryCall(regExpSource, value, []);

        if (typeof source !== 'string') {
            return className;
        }

        var flags = '';

        for (var index = 0; index < regExpFlags.length; index++) {
            if (tryCall(regExpFlags[index][1], value, []) === true) {
                flags += regExpFlags[index][0];
            }
        }

        return '/' + source + '/' + flags;
    }

    function describeObject(value, className, subtype, length) {
        switch (subtype) {
            case 'array':
            case 'typedarray':
                return className + '(' + length + ')';
            case 'map':
            case 'set':
                return className + '(' + length + ')';
            case 'error':
                return describeError(value, className);
            case 'regexp':
                return describeRegExp(value, className);
            default:
                return className;
        }
    }

    function describe(value) {
        var type = typeof value;

        switch (type) {
            case 'undefined':
                return {type: type, description: 'undefined'};
            case 'boolean':
            case 'number':
                return {type: type, value: value, description: '' + value};
            case 'string':
                return {type: type, value: value, description: value};
            case 'bigint':
                return {type: type, description: reflectApply(bigIntToString, value, [])};
            case 'symbol':
                return {type: type, description: reflectApply(symbolToString, value, [])};
            default:
                break;
        }

        if (value === null) {
            return {type: 'null', description: 'null'};
        }

        var className = findClassName(value);

        if (type === 'function') {
            var source = tryCall(functionToString, value, []);
            var name = readOwnData(value, 'name');

            return {
                type: type, className: 'Function', subtype: '', length: -1, name: typeof name === 'string' ? name : '',
                description: typeof source === 'string' ? source : 'function () { [native code] }'
            };
        }

        var subtype = findSubtype(value);
        var length = findLength(value, subtype);

        return {
            type: 'object', className: className, subtype: subtype, length: typeof length === 'number' ? length : -1,
            description: describeObject(value, className, subtype, length)
        };
    }

    // Lists the properties of an object: its own ones, then those of its prototypes that no nearer object has, unless ownOnly. Returns
    // [descriptions, values, prototype]: per property a plain object (name, symbol, own, enumerable, configurable, writable, accessor) and
    // its value, or its getter and setter as [getter, setter].
    function listProperties(object, ownOnly) {
        var descriptions = [];
        var values = [];
        var seen = createObject(null);
        var symbols = [];
        var prototype = tryCall(getPrototypeOf, undefined, [object]);

        for (var current = object; current !== null && current !== undefined; current = tryCall(getPrototypeOf, undefined, [current])) {
            var keys = tryCall(ownKeys, undefined, [current]);

            for (var index = 0; keys !== undefined && index < keys.length; index++) {
                var key = keys[index];
                var symbol = typeof key === 'symbol';

                if (symbol ? reflectApply(arrayIndexOf, symbols, [key]) >= 0 : seen[key] === true) {
                    continue;
                }

                if (symbol) {
                    append(symbols, key);
                } else {
                    seen[key] = true;
                }

                var descriptor = tryCall(getOwnPropertyDescriptor, undefined, [current, key]);

                if (descriptor === undefined) {
                    continue;
                }

                var accessor = !isDataDescriptor(descriptor);

                append(descriptions, {
                    name: symbol ? reflectApply(symbolToString, key, []) : key, symbol: symbol, own: current === object,
                    enumerable: descriptor.enumerable === true, configurable: descriptor.configurable === true,
                    writable: descriptor.writable === true, accessor: accessor
                });
                append(values, accessor ? [descriptor.get, descriptor.set] : descriptor.value);
            }

            if (ownOnly) {
                break;
            }
        }

        return [descriptions, values, prototype];
    }

    function evaluateGlobal(source) {
        try {
            return [true, (0, directEval)(source)];
        } catch (error) {
            return [false, error];
        }
    }

    // Creates the function of a console from its catch-all object: a generator that evaluates each source it receives in a scope object (its
    // second argument), with the intrinsic eval as its first one, and yields [true, result] or [false, thrown value]. Its declarations stay in
    // the generator for the later sources; a name that neither the scope, the declarations nor the global object have resolves in the
    // catch-all object.
    var createConsoleFunction = (0, directEval)('(function (sc4j$catchAll) {\n' +
                                                '    with (sc4j$catchAll) {\n' +
                                                '        return function* (eval, sc4j$scope) {\n' +
                                                '            var sc4j$result;\n' +
                                                '            with (sc4j$scope) {\n' +
                                                '                while (true) {\n' +
                                                '                    var sc4j$source = yield sc4j$result;\n' +
                                                '                    try {\n' +
                                                '                        sc4j$result = [true, eval(sc4j$source)];\n' +
                                                '                    } catch (sc4j$error) {\n' +
                                                '                        sc4j$result = [false, sc4j$error];\n' +
                                                '                    }\n' +
                                                '                }\n' +
                                                '            }\n' +
                                                '        };\n' +
                                                '    }\n' +
                                                '})');

    // Evaluates a source in the scopes of a paused frame, the objects of its local and closure variables, with the intrinsic eval as its first
    // argument; it is called with the frame's this value.
    var frameFunction = (0, directEval)('(function (eval, sc4j$local, sc4j$closure, sc4j$source) {\n' +
                                        '    with (sc4j$closure) {\n' +
                                        '        with (sc4j$local) {\n' +
                                        '            try {\n' +
                                        '                return [true, eval(sc4j$source)];\n' +
                                        '            } catch (sc4j$error) {\n' +
                                        '                return [false, sc4j$error];\n' +
                                        '            }\n' +
                                        '        }\n' +
                                        '    }\n' +
                                        '})');

    // Creates the catch-all object of a console: it has every string name that the global object has not; reading one reads it from the scope
    // or throws a ReferenceError, and assigning one defines it on the scope. The traps of typeof and of a read are the same, so that typeof of a
    // name that does not exist throws a ReferenceError too.
    function createCatchAll(scope) {
        var handler = createObject(null);

        handler.has = function (target, name) {
            return typeof name === 'string' && !(name in globalObject);
        };
        handler.get = function (target, name) {
            if (typeof name !== 'string') {
                return undefined;
            }

            if (name in scope) {
                return scope[name];
            }

            throw new ReferenceErrorType(name + ' is not defined');
        };
        handler.set = function (target, name, value) {
            defineData(scope, name, value);

            return true;
        };

        return new ProxyType(createObject(null), handler);
    }

    // Evaluates a source in the console of a scope object, created at its first evaluation, and again after an evaluation that the machine
    // stopped ended it; an evaluation while an earlier one of the same console runs, as from a pause within it, gives an error.
    function evaluateConsole(scope, thisValue, source) {
        var console = reflectApply(weakMapGet, consoles, [scope]);

        if (console === undefined || console.done) {
            // For the global object the catch-all object is empty. A name that does not exist is then unresolvable: reading it throws a
            // ReferenceError, typeof returns 'undefined', and assigning it in sloppy code defines it on the global object.
            var catchAll = scope === globalObject ? createObject(null) : createCatchAll(scope);

            console = createObject(null);
            console.generator = reflectApply(createConsoleFunction(catchAll), thisValue, [directEval, scope]);
            console.done = false;
            reflectApply(generatorNext, console.generator, []);
            reflectApply(weakMapSet, consoles, [scope, console]);
        }

        var step;

        try {
            step = reflectApply(generatorNext, console.generator, [source]);
        } catch (error) {
            if (error instanceof TypeErrorType) {
                return [false, new ErrorType('The console runs an earlier evaluation, which paused')];
            }

            return [false, error];
        }

        if (step.done === true) {
            console.done = true;

            return evaluateConsole(scope, thisValue, source);
        }

        // The generator references the yielded array until the next source. Clearing the element removes that reference to the value.
        var result = [step.value[0], step.value[1]];

        step.value[1] = undefined;

        return result;
    }

    // Copies the own data properties of a scope object of a frame into an object without prototype.
    function copyScope(scope) {
        var copy = createObject(null);
        var keys = ownKeys(scope);

        for (var index = 0; index < keys.length; index++) {
            defineData(copy, keys[index], scope[keys[index]]);
        }

        return copy;
    }

    // Returns an object without prototype with the own data properties of a scope object whose values are no longer those of its copy.
    function findChanges(scope, copy) {
        var changes = createObject(null);
        var keys = ownKeys(copy);

        for (var index = 0; index < keys.length; index++) {
            var descriptor = getOwnPropertyDescriptor(scope, keys[index]);

            if (descriptor !== undefined && isDataDescriptor(descriptor) && !isSameValue(descriptor.value, copy[keys[index]])) {
                defineData(changes, keys[index], descriptor.value);
            }
        }

        return changes;
    }

    // Evaluates code in the scopes of a paused frame: the objects of its local and closure variables, with this set to the frame's this value.
    // Returns [completed, result or thrown value, changed local variables, changed closure variables].
    function evaluateFrame(local, closure, thisValue, source) {
        var localCopy = copyScope(local);
        var closureCopy = copyScope(closure);
        var result = reflectApply(frameFunction, thisValue, [directEval, local, closure, source]);

        return [result[0], result[1], findChanges(local, localCopy), findChanges(closure, closureCopy)];
    }

    // Calls a function declaration, compiled as global code, with this value and the arguments after these two.
    function callFunction(declaration, thisValue) {
        var argumentList = reflectApply(arraySlice, arguments, [2]);

        try {
            var target = (0, directEval)('(' + declaration + '\n)');

            return [true, reflectApply(target, thisValue, argumentList)];
        } catch (error) {
            return [false, error];
        }
    }

    function findPrototype(value) {
        return tryCall(getPrototypeOf, undefined, [value]);
    }

    return {
        describe: describe,
        findPrototype: findPrototype,
        listProperties: listProperties,
        evaluateGlobal: evaluateGlobal,
        evaluateConsole: evaluateConsole,
        evaluateFrame: evaluateFrame,
        callFunction: callFunction
    };
})
