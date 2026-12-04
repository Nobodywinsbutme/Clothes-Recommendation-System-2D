const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const Module = require("node:module");
const ts = require("typescript");
const filename = path.resolve(__dirname, "../lib/outfits.ts");
const compiled = ts.transpileModule(fs.readFileSync(filename, "utf8"), {
  compilerOptions: {
    module: ts.ModuleKind.CommonJS,
    target: ts.ScriptTarget.ES2022,
  },
});
const source = new Module(filename, module);
source._compile(compiled.outputText, filename);
const { OUTFITS, recommendOutfit, filterOutfits } = source.exports;

test("recommendations respond to preferences and exclude rejected looks", () => {
  const answers = {
    style: ["minimalist"],
    occasion: ["work"],
    palette: ["mono"],
    season: ["winter"],
  };
  assert.equal(recommendOutfit(answers).id, "look-6");
  assert.notEqual(recommendOutfit(answers, ["look-6"]).id, "look-6");
});
test("refinement still returns a different look after every sample was rejected", () => {
  const rejected = OUTFITS.map((item) => item.id);
  const outfit = recommendOutfit({}, rejected);
  assert.ok(outfit);
  assert.notEqual(outfit.id, rejected.at(-1));
});
test("search is case insensitive, trims whitespace, and matches tags", () => {
  assert.equal(
    filterOutfits(OUTFITS, "For you", "  OFFICE CHIC ", [])[0].id,
    "look-2",
  );
  assert.ok(
    filterOutfits(OUTFITS, "For you", "minimalist", []).every((item) =>
      item.tags.includes("minimalist"),
    ),
  );
  assert.deepEqual(filterOutfits(OUTFITS, "For you", "no-such-outfit", []), []);
});
test("Loved contains only liked outfits and handles an empty collection", () => {
  assert.deepEqual(filterOutfits(OUTFITS, "Loved", "", []), []);
  assert.deepEqual(
    filterOutfits(OUTFITS, "Loved", "", ["look-7"]).map((item) => item.id),
    ["look-7"],
  );
});
test("Latest and Most loved sort correctly without mutating the source", () => {
  const order = OUTFITS.map((item) => item.id);
  const latest = filterOutfits(OUTFITS, "Latest", "", []);
  const loved = filterOutfits(OUTFITS, "Most loved", "", []);
  assert.equal(latest[0].id, "look-5");
  assert.equal(loved[0].id, "look-6");
  assert.deepEqual(
    OUTFITS.map((item) => item.id),
    order,
  );
});

test("updated questionnaire ranks intent and keeps the requested separates layout", () => {
  assert.equal(recommendOutfit({ layout: ["Top + skirt"] }).id, "look-7");
  assert.notEqual(recommendOutfit({ layout: ["Top + trousers"] }).id, "look-7");
  assert.equal(recommendOutfit({ layout: ["Top + skirt"] }, ["look-7"]).id, "look-7");
  assert.equal(recommendOutfit({ style: ["Edgy"], occasion: ["Work"], palette: ["Dark neutrals"] }).id, "look-6");
});
