// Regenerates the SkyHelper-Networth parity fixtures in shared/src/test/resources/networth/ after the Java port
// (shared/.../networth) was updated to a newer SkyHelper-Networth commit. Needs Node.js and a clone of
// https://github.com/Altpapier/SkyHelper-Networth (no npm install: axios/prismarine-nbt are stubbed, nothing is fetched).
// Usage: node handler-cases.js <SkyHelper-Networth dir> shared/src/test/resources/networth/skyhelper-handler-cases.json
// Extracts SkyHelper-Networth's handler test tables (tests/handlers/*.test.js) into one JSON fixture.
// Each case gets the catalog entries the handler looked up while running it once.
const Module = require('module');
const path = require('path');
const fs = require('fs');
const root = path.resolve(process.argv[2]);
const itemsMapPath = path.join(root, 'constants', 'itemsMap.js');
const captured = {};
let current = null;
let mockItems = null;
let lookups = null;
const itemsMapProxy = {
  getHypixelItemInformationFromId: (id) => {
    const r = mockItems ? mockItems(id) : undefined;
    if (lookups && r !== undefined) lookups[id] = JSON.parse(JSON.stringify(r));
    return r;
  },
  setItems: () => {}, itemsBackupLoaded: false,
};
const origLoad = Module._load;
Module._load = function (request, parent, isMain) {
  if (request.endsWith('BaseHandlerTest')) {
    return class { constructor(H, cases) { captured[current] = { H, cases }; } runTests() {} };
  }
  if (request === 'axios' || request === 'prismarine-nbt') return {};
  try {
    const resolved = Module._resolveFilename(request, parent, isMain);
    if (resolved.toLowerCase() === itemsMapPath.toLowerCase()) return itemsMapProxy;
    if (resolved.endsWith(path.join('managers', 'NetworthManager.js'))) return {};
  } catch (e) {}
  return origLoad.apply(this, arguments);
};
global.describe = () => {}; global.it = () => {}; global.expect = () => {};
global.jest = {
  fn: (impl) => impl || (() => {}),
  mock: (p, factory) => {
    if (p.endsWith('itemsMap') && factory) mockItems = factory().getHypixelItemInformationFromId;
  },
};
const dir = path.join(root, 'tests', 'handlers');
const out = {};
const ser = (o) => JSON.parse(JSON.stringify(o, (k, v) => (typeof v === 'bigint' ? Number(v) : v)));
for (const f of fs.readdirSync(dir).filter((f) => f.endsWith('.test.js')).sort()) {
  current = f.replace('.test.js', '');
  mockItems = null;
  const src = fs.readFileSync(path.join(dir, f), 'utf8');
  // jest hoists jest.mock above the requires; do the same by running the mock calls first
  const mockMatch = src.match(/jest\.mock\('..\/..\/constants\/itemsMap',[\s\S]*?\n\}\);/);
  if (mockMatch) eval(mockMatch[0]);
  require(path.join(dir, f));
  const { H, cases } = captured[current];
  out[current] = cases.map((c) => {
    const s = ser(c);
    lookups = {};
    try {
      const h = new H();
      if (h.applies(c.item)) h.calculate(c.item, c.prices);
    } catch (e) { console.log(current, e.message); }
    s.catalog = lookups;
    lookups = null;
    return s;
  });
}
fs.writeFileSync(process.argv[3], JSON.stringify({ _source: "Generated from SkyHelper-Networth tests/handlers/*.test.js (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier. See META-INF/licenses/SkyHelper-Networth-LICENSE.", cases: out }, null, 1) + String.fromCharCode(10));
console.log(Object.keys(out).length, Object.values(out).reduce((a, c) => a + c.length, 0));
