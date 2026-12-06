// Regenerates the SkyHelper-Networth parity fixtures in shared/src/test/resources/networth/ after the Java port
// (shared/.../networth) was updated to a newer SkyHelper-Networth commit. Needs Node.js and a clone of
// https://github.com/Altpapier/SkyHelper-Networth (no npm install: axios/prismarine-nbt are stubbed, nothing is fetched).
// Usage: node profile.js <SkyHelper-Networth dir> <fixture> <fixture>  (reads the fixture's "input", rewrites "expected")
// Runs SkyHelper-Networth's ProfileNetworthCalculator once on a hand-made profile (fixed prices and item data) and
// writes input + expected output for the Java parity test.
const Module = require('module');
const path = require('path');
const fs = require('fs');
const root = path.resolve(process.argv[2]);
const origLoad = Module._load;
const manager = {
  getCachePrices: () => true, getPricesRetries: () => 3, getCachePricesTime: () => 300000, getOnlyNetworth: () => false,
  getIncludeItemData: () => false, getSortItems: () => false, getStackItems: () => false, itemsPromise: Promise.resolve(),
};
Module._load = function (request, parent, isMain) {
  if (request === 'axios' || request === 'prismarine-nbt') return {};
  try {
    const resolved = Module._resolveFilename(request, parent, isMain);
    if (resolved.endsWith(path.join('managers', 'NetworthManager.js'))) return manager;
  } catch (e) {}
  return origLoad.apply(this, arguments);
};
const raw = JSON.parse(fs.readFileSync(process.argv[3], 'utf8'));
const input = raw.input ?? raw;
require(path.join(root, 'constants', 'itemsMap.js')).setItems(input.catalog);
const ProfileNetworthCalculator = require(path.join(root, 'calculators', 'ProfileNetworthCalculator.js'));
const profileData = { profile: { bank_account: input.coins.personalBank }, currencies: { coin_purse: input.coins.purse } };
const pick = (r) => ({
  networth: r.networth, unsoulboundNetworth: r.unsoulboundNetworth,
  types: Object.fromEntries(Object.entries(r.types).map(([k, v]) => [k, {
    total: v.total, unsoulboundTotal: v.unsoulboundTotal,
    items: v.items.map((i) => ({ name: i.name, id: i.id, customId: i.customId, price: i.price, basePrice: i.basePrice,
      soulboundPortion: i.soulboundPortion ?? 0, soulbound: !!i.soulbound, cosmetic: !!i.cosmetic, count: i.count ?? 1 })),
  }])),
});
(async () => {
  const items = JSON.parse(JSON.stringify(input.items));
  const calc = ProfileNetworthCalculator.fromPreParsed(profileData, items, input.coins.bank);
  const all = await calc.getNetworth({ prices: input.prices, stackItems: false, sortItems: false });
  const calc2 = ProfileNetworthCalculator.fromPreParsed(profileData, JSON.parse(JSON.stringify(input.items)), input.coins.bank);
  const nonCosmetic = await calc2.getNonCosmeticNetworth({ prices: input.prices, stackItems: false, sortItems: false });
  const out = {
    _source: 'Input written for SkySens; expected values from running SkyHelper-Networth (https://github.com/Altpapier/SkyHelper-Networth, commit 2d01661, MIT License, Copyright (c) 2022 Altpapier) ProfileNetworthCalculator on it.',
    input, expected: { all: pick(all), nonCosmetic: pick(nonCosmetic) },
  };
  fs.writeFileSync(process.argv[4], JSON.stringify(out, null, 1) + String.fromCharCode(10));
  console.log('all', all.networth, all.unsoulboundNetworth, 'nonCosmetic', nonCosmetic.networth, nonCosmetic.unsoulboundNetworth);
  for (const [k, v] of Object.entries(all.types)) console.log(k, v.total, v.unsoulboundTotal, v.items.map((i) => i.name + '=' + Math.round(i.price)).join('; '));
  console.log('--- nonCosmetic');
  for (const [k, v] of Object.entries(nonCosmetic.types)) console.log(k, v.total, v.unsoulboundTotal, v.items.map((i) => i.name + '=' + Math.round(i.price)).join('; '));
})();
