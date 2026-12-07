// The second part of the frame script (after frame-features.js): classes with private and static fields, async functions waiting on
// promises across frames, BigInt, optional chaining, Math.random, Date.now and the host functions hostAdd, hostGameValue and hostLog.
class Ship {
    #fuel;
    static count = 0;

    constructor(name, fuel) {
        this.name = name;
        this.#fuel = fuel;
        Ship.count++;
    }

    get fuel() {
        return this.#fuel;
    }

    burn(x) {
        this.#fuel = Math.max(0, this.#fuel - x);
        return this;
    }

    get label() {
        return `${this.name}:${this.#fuel}`;
    }
}

class Carrier extends Ship {
    interceptors = [];

    launch() {
        this.interceptors.push({id: this.interceptors.length});
        return this.interceptors.length;
    }
}

const fleet = [new Ship('s', 100), new Carrier('c', 300)];

let asyncLog = [];
const gates = [];

function gate() {
    let r;
    const p = new Promise((res) => {
        r = res;
    });
    gates.push(r);
    return p;
}

async function mission(id) {
    asyncLog.push(`start${id}`);
    const a = await gate();
    asyncLog.push(`mid${id}:${a}`);
    const b = await gate();
    asyncLog.push(`end${id}:${a + b}`);
    return a * b;
}

let missionResults = [];
let bigN = 1n;

extraFrame = function (n) {
    const [s, c] = fleet;
    s.burn(n % 7);
    const launched = c.launch();
    if (n % 5 === 0) mission(n).then((v) => missionResults.push(v));
    if (n % 2 === 1 && gates.length) gates.shift()(n);
    bigN = (bigN * 3n + BigInt(n)) % 1000000007n;
    const opt = fleet[2]?.name ?? 'none';
    const log = asyncLog.splice(0).join(',');
    const host = typeof hostAdd === 'function' ? hostAdd(n, 0.5) + '/' + hostGameValue(n) : '-';
    if (typeof hostLog === 'function') hostLog('frame ' + n);
    return `x[${s.label} ${c.label} l=${launched} ships=${Ship.count} big=${bigN} opt=${opt} log=${log} res=${missionResults.join('/')} host=${host} mr=${Math.random()} now=${Date.now()}]`;
};
