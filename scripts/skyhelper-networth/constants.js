// Regenerates the SkyHelper-Networth parity fixtures in shared/src/test/resources/networth/ after the Java port
// (shared/.../networth) was updated to a newer SkyHelper-Networth commit. Needs Node.js and a clone of
// https://github.com/Altpapier/SkyHelper-Networth (no npm install: axios/prismarine-nbt are stubbed, nothing is fetched).
// Usage: node constants.js <SkyHelper-Networth dir> shared/src/test/resources/networth/skyhelper-constants.json
// Dumps SkyHelper-Networth's constants (constants/*.js) for the Java parity test.
const path = require('path');
const fs = require('fs');
const root = path.resolve(process.argv[2]);
const c = (f) => require(path.join(root, 'constants', f));
const aw = c('applicationWorth');
const misc = c('misc');
const pets = c('pets');
const out = {
  _source: 'Generated from SkyHelper-Networth constants/*.js (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661). MIT License, Copyright (c) 2022 Altpapier. See META-INF/licenses/SkyHelper-Networth-LICENSE.',
  applicationWorth: aw.APPLICATION_WORTH,
  enchantmentsWorth: aw.ENCHANTMENTS_WORTH,
  reforges: c('reforges').REFORGES,
  prestiges: c('prestiges').PRESTIGES,
  misc: Object.fromEntries(Object.entries(misc).map(([k, v]) => [k, v instanceof Set ? [...v] : v])),
  pets: pets,
};
fs.writeFileSync(process.argv[3], JSON.stringify(out, null, 1) + String.fromCharCode(10));
console.log(Object.keys(out.misc), Object.keys(out.pets));
