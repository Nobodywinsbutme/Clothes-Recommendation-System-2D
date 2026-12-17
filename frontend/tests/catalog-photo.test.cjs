const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const ts = require("typescript");
const path = require("node:path");
const Module = require("node:module");

function load(relative) {
  const filename = path.resolve(__dirname, relative);
  const source = new Module(filename, module);
  source._compile(ts.transpileModule(fs.readFileSync(filename, "utf8"), {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
  }).outputText, filename);
  return source.exports;
}
const { catalogPhotoPath } = load("../lib/catalog-photo.ts");
const { GET } = load("../app/catalog-photo/[filename]/route.ts");
const photo = filename => GET(null, { params: Promise.resolve({ filename }) });

test("catalog paths use the mounted root and preserve legacy subdirectories", () => {
  for (const prefix of ["", "img/", "all_outfits/items/", "img/all_outfits/items/"]) {
    assert.equal(catalogPhotoPath(prefix + "bag_001.png"), "bag_001.png");
  }
  assert.equal(catalogPhotoPath("img/A B;/file.jpg"), "A%20B%3B/file.jpg");
});

test("fallback serves catalog photos only", async () => {
  for (const name of ["missing.png", "../bag_001.png", "items.jsonl"]) {
    assert.equal((await photo(name)).status, 404);
  }
  for (const name of ["bag_001.png", "pinterest_00015b9d0c08164ed3b5dbb4613bb143_00.jpg"]) {
    const response = await photo(name);
    assert.equal(response.status, 200);
    assert.equal(response.headers.get("content-type"), name.endsWith(".png") ? "image/png" : "image/jpeg");
    assert.ok((await response.arrayBuffer()).byteLength > 0);
  }
});
