// Writes NaN values into float16, float32 and float64 memory through every typed-array and DataView store and returns the stored bits as
// "type store source = hex" lines joined by ";". The hex digits are the bits of the element, most significant first.
(() => {
    // Type label, array type, another float array type, width in bits.
    const types = [
        ["f16", Float16Array, Float64Array, 16],
        ["f32", Float32Array, Float64Array, 32],
        ["f64", Float64Array, Float32Array, 64]
    ];
    // NaN values computed in different ways, including NaN bits written as integers and read as floats.
    const sources = [
        ["NaN", () => NaN],
        ["0/0", () => 0 / 0],
        ["Infinity-Infinity", () => Infinity - Infinity],
        ["sqrt(-1)", () => Math.sqrt(-1)],
        ["-NaN", () => -NaN],
        ["Number('x')", () => Number("x")],
        ["signaling-f32", () => new Float32Array(new Uint32Array([0xff800001]).buffer)[0]],
        ["signaling-f64", () => new Float64Array(new Uint32Array([1, 0xfff00000]).buffer)[0]],
        ["negative-f64", () => new Float64Array(new Uint32Array([0, 0xfff80000]).buffer)[0]]
    ];
    // Stores that return an array whose element 0 holds the value; F is the array type, G another float array type.
    const stores = [
        ["element", (F, G, x) => {
            const a = new F(1);
            a[0] = x;
            return a;
        }],
        ["string-key", (F, G, x) => {
            const a = new F(1);
            a["0"] = x;
            return a;
        }],
        ["compound", (F, G, x) => {
            const a = new F(1);
            a[0] += x;
            return a;
        }],
        ["defineProperty", (F, G, x) => {
            const a = new F(1);
            Object.defineProperty(a, "0", {value: x});
            return a;
        }],
        ["Reflect.set", (F, G, x) => {
            const a = new F(1);
            Reflect.set(a, 0, x);
            return a;
        }],
        ["subarray", (F, G, x) => {
            const a = new F(2);
            a.subarray(1)[0] = x;
            return a.subarray(1);
        }],
        ["fill", (F, G, x) => new F(1).fill(x)],
        ["Array.fill", (F, G, x) => Array.prototype.fill.call(new F(1), x)],
        ["set-array", (F, G, x) => {
            const a = new F(1);
            a.set([x]);
            return a;
        }],
        ["set-typed", (F, G, x) => {
            const a = new F(1);
            a.set(new G([x]));
            return a;
        }],
        ["new-array", (F, G, x) => new F([x])],
        ["new-typed", (F, G, x) => new F(new G([x]))],
        ["from", (F, G, x) => F.from([x])],
        ["of", (F, G, x) => F.of(x)],
        ["with", (F, G, x) => new F(1).with(0, x)],
        ["map", (F, G, x) => new F(1).map(() => x)],
        ["slice", (F, G, x) => new F([x]).slice(0)]
    ];
    const hex = (view, width, little) => {
        if (width === 16) {
            return view.getUint16(0, little).toString(16).padStart(4, "0");
        }
        if (width === 32) {
            return view.getUint32(0, little).toString(16).padStart(8, "0");
        }
        const high = view.getUint32(little ? 4 : 0, little);
        const low = view.getUint32(little ? 0 : 4, little);
        return high.toString(16).padStart(8, "0") + low.toString(16).padStart(8, "0");
    };
    const lines = [];
    for (const [type, F, G, width] of types) {
        for (const [store, make] of stores) {
            for (const [source, nan] of sources) {
                const a = make(F, G, nan());
                const view = new DataView(a.buffer, a.byteOffset, a.BYTES_PER_ELEMENT);
                lines.push(type + " " + store + " " + source + " = " + hex(view, width, true));
            }
        }
        for (const little of [true, false]) {
            for (const [source, nan] of sources) {
                const view = new DataView(new ArrayBuffer(8));
                view["setFloat" + width](0, nan(), little);
                lines.push(type + " DataView-" + (little ? "little" : "big") + " " + source + " = " + hex(view, width, little));
            }
        }
    }
    return lines.join(";");
})()
