// The installer of ScriptApiDefinition. The host functions are globals whose names are their paths, such as game.unit.remove. The global
// sc4j.openNamespaces moves them into objects; sc4j.closeNamespaces freezes the script namespaces after the preludes ran. Each function removes
// itself from the global object.
(function () {
    'use strict';

    const HOST_NAME = 'host';

    const define = (object, name, value) =>
        Object.defineProperty(object, name, {value: value, writable: true, enumerable: true, configurable: true});
    const defineHidden = (name, value) => Object.defineProperty(globalThis, name, {value: value, configurable: true});

    // The namespaces by path; the empty path is the object host.
    const objects = new Map([['', {}]]);
    // The script namespaces and their inner namespaces.
    const scriptObjects = [];

    // Splits a path into the path of the outer namespace and the name of the member.
    const split = path => {
        const separator = path.lastIndexOf('.');

        return [path.slice(0, Math.max(separator, 0)), path.slice(separator + 1)];
    };

    // Creates the namespaces, in an order in which an outer namespace comes before its inner ones, and moves the functions into them.
    defineHidden('sc4j.openNamespaces', (globalNames, namespacePaths, functionPaths) => {
        delete globalThis['sc4j.openNamespaces'];

        for (const name of [HOST_NAME, ...globalNames]) {
            if (name in globalThis) {
                throw new Error(`The scripts already have a global ${name}.`);
            }
        }

        for (const path of namespacePaths) {
            const [outerPath, name] = split(path);
            const object = {};

            objects.set(path, object);
            define(objects.get(outerPath), name, object);

            if (globalNames.includes(path.split('.', 1)[0])) {
                scriptObjects.push(object);
            }
        }

        for (const path of functionPaths) {
            const [outerPath, name] = split(path);
            const target = globalThis[path];

            delete globalThis[path];

            Object.defineProperty(target, 'name', {value: name});
            define(objects.get(outerPath), name, target);
        }

        for (const name of globalNames) {
            Object.defineProperty(globalThis, name, {value: objects.get(name)});
        }

        defineHidden(HOST_NAME, objects.get(''));
    });

    defineHidden('sc4j.closeNamespaces', () => {
        delete globalThis['sc4j.closeNamespaces'];
        delete globalThis[HOST_NAME];

        for (const object of scriptObjects) {
            for (const key of Reflect.ownKeys(object)) {
                Object.defineProperty(object, key, {enumerable: false});
            }

            Object.freeze(object);
        }
    });
})();
