// The frame script of the script machine tests: one call of frame(n) per game frame returns one output line. It keeps state across
// frames in closures, getters, Map, Set and WeakMap keys, symbols, iterators, generators, template call sites, promises and timers kept
// in the script; buildBig() adds a heap of 25,000 linked records.
var currentFrame = 0;

var rng = (function () {
    var s = 12345;
    return {
        next: function () {
            s ^= s << 13;
            s ^= s >>> 17;
            s ^= s << 5;
            return (s >>> 0) / 4294967296;
        },
        int: function (n) {
            return Math.floor(this.next() * n);
        }
    };
})();

var pendingLog = [];

function plog(x) {
    pendingLog.push(x);
}

// timer-like queue kept in JS
var timers = [];
var nextTimerId = 1;

function after(frames, fn) {
    var t = {id: nextTimerId++, at: currentFrame + frames, every: 0, fn: fn};
    timers.push(t);
    return t.id;
}

function every(frames, fn) {
    var t = {id: nextTimerId++, at: currentFrame + frames, every: frames, fn: fn};
    timers.push(t);
    return t.id;
}

function cancel(id) {
    for (var i = 0; i < timers.length; i++) {
        if (timers[i].id === id) {
            timers.splice(i, 1);
            return true;
        }
    }
    return false;
}

function runTimers() {
    var due = timers.filter(function (t) {
        return t.at <= currentFrame;
    });
    due.sort(function (a, b) {
        return a.at - b.at || a.id - b.id;
    });
    for (var i = 0; i < due.length; i++) {
        var t = due[i];
        if (timers.indexOf(t) < 0) continue;
        if (t.every) t.at += t.every; else timers.splice(timers.indexOf(t), 1);
        t.fn();
    }
}

// closures
function makeCounter(step) {
    var c = 0;
    return {
        inc: function () {
            c += step;
            return c;
        }, get: function () {
            return c;
        }
    };
}

var counters = [makeCounter(1), makeCounter(3), makeCounter(7)];

// ES5 classes with getters
function Unit(id, hp) {
    this.id = id;
    this._hp = hp;
}

Object.defineProperty(Unit.prototype, 'hp', {
    get: function () {
        return this._hp;
    },
    set: function (v) {
        this._hp = Math.max(0, v);
    }
});
Object.defineProperty(Unit.prototype, 'alive', {
    get: function () {
        return this._hp > 0;
    }
});

function Hero(id, hp, name) {
    Unit.call(this, id, hp);
    this.name = name;
}

Hero.prototype = Object.create(Unit.prototype);
Hero.prototype.constructor = Hero;
Object.defineProperty(Hero.prototype, 'title', {
    get: function () {
        return this.name + '#' + this.id;
    }
});

var units = [];
for (var i = 0; i < 20; i++) units.push(i % 5 === 0 ? new Hero(i, 100, 'h' + i) : new Unit(i, 50 + i));
var stats = {
    kills: 0, get ratio() {
        return this.kills / (currentFrame + 1);
    }
};

// Map / Set / WeakMap with object keys
var byUnit = new Map();
var seen = new Set();
var meta = new WeakMap();
units.forEach(function (u) {
    byUnit.set(u, {dmg: 0});
    meta.set(u, {born: 0});
});

// symbols
var symTag = Symbol('tag');
units[0][symTag] = 'first';
units[1][Symbol.for('test.shared')] = 1;

// iterator kept across frames
var iterSet = new Set([10, 20, 30, 40, 50, 60, 70, 80, 90]);
var setIter = iterSet.values();

// generator kept across frames
function* waveGen() {
    var w = 0;
    while (true) {
        var cmd = yield w;
        w += (cmd || 1);
    }
}

var waves = waveGen();
waves.next();

// tagged template: call-site object identity
var firstStrings = null;
var tagSame = 0;

function tag(strings) {
    var vals = Array.prototype.slice.call(arguments, 1);
    if (firstStrings === null) firstStrings = strings; else if (firstStrings === strings) tagSame++;
    return strings.raw.join('_') + vals.join(',');
}

function tagged(n) {
    return tag`f${n}:${n * 2}`;
}

// promises
function deferred() {
    var d = {};
    d.promise = new Promise(function (res, rej) {
        d.resolve = res;
        d.reject = rej;
    });
    return d;
}

// large heap (enabled by setup)
var big = null;
var bigMap = null;

function buildBig() {
    big = [];
    for (var i = 0; i < 25000; i++) big.push({id: i, name: 'r' + i, vals: [i, i * 2, i % 7], next: null});
    for (i = 1; i < 25000; i++) big[i - 1].next = big[i];
    bigMap = new Map();
    for (i = 0; i < 5000; i++) bigMap.set('k' + i, big[i * 5]);
}

var extraFrame = null;

function frame(n) {
    currentFrame = n;
    var out = ['f' + n];
    if (pendingLog.length) {
        out.push('log=' + pendingLog.join(','));
        pendingLog = [];
    }
    runTimers();
    out.push('r=' + rng.int(1000000));
    counters.forEach(function (c) {
        c.inc();
    });
    out.push('c=' + counters.map(function (c) {
        return c.get();
    }).join('/'));

    var u = units[rng.int(units.length)];
    u.hp = u.hp - rng.int(30);
    byUnit.get(u).dmg++;
    if (!u.alive && !seen.has(u)) {
        seen.add(u);
        stats.kills++;
    }
    meta.get(u).born = n;
    out.push('u=' + (u instanceof Hero ? u.title : u.id) + ':' + u.hp + ' k=' + stats.kills + ' ratio=' + stats.ratio.toFixed(4));

    var it = setIter.next();
    if (it.done) {
        setIter = iterSet.values();
        it = setIter.next();
    }
    out.push('it=' + it.value);
    out.push('w=' + waves.next(n % 3).value);
    out.push('t=' + tagged(n) + ' same=' + tagSame);
    out.push('sym=' + units[0][symTag] + (units[1][Symbol.for('test.shared')]++));

    if (n % 4 === 0) {
        var d = deferred();
        var id = n;
        d.promise.then(function (v) {
            return v * 2;
        })
            .then(function (v) {
                plog('then' + id + '=' + v);
            })
            .finally(function () {
                plog('fin' + id);
            });
        after(3, function () {
            d.resolve(id);
        });
        var parts = [deferred(), deferred(), deferred()];
        Promise.all(parts.map(function (p) {
            return p.promise;
        })).then(function (vs) {
            plog('all' + id + '=' + vs.join('+'));
        });
        after(1, function () {
            parts[0].resolve('a');
        });
        after(2, function () {
            parts[1].resolve('b');
        });
        after(5, function () {
            parts[2].resolve('c');
        });
    }
    if (n % 6 === 0) {
        var rid = every(2, function () {
            plog('ev');
        });
        after(5, function () {
            cancel(rid);
        });
    }
    if (big) {
        var sum = 0;
        for (var i = 0; i < 200; i++) {
            var r = big[rng.int(big.length)];
            r.vals.push(n);
            if (r.vals.length > 8) r.vals.shift();
            sum += r.vals.length;
        }
        var k = 'k' + rng.int(5000);
        bigMap.set(k, big[rng.int(big.length)]);
        sum += bigMap.get(k).id;
        out.push('big=' + sum + '/' + bigMap.size);
    }
    out.push('wm=' + meta.has(u) + ' mapsz=' + byUnit.size + ' seen=' + seen.size + ' timers=' + timers.length);
    out.push('math=' + (Math.sin(n) * Math.exp(n % 10) + Math.atan2(n, 3) + Math.pow(1.0001, n) + Math.sqrt(n)));
    if (extraFrame) out.push(extraFrame(n));
    return out.join(' ');
}
