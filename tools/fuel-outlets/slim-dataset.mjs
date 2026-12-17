// Produces the slim outlet file bundled in the jar from the India Fuel Outlets dataset.
//
// Usage: node tools/fuel-outlets/slim-dataset.mjs <input.geojson[.gz]> <output.geojson.gz>
//
// Keeps only the fields the app reads. Drops `operator` (dealer personal names),
// `name`, `address`, `labels`, `source_url` and other columns we do not use.
import fs from 'node:fs';
import zlib from 'node:zlib';

const KEPT_PROPERTIES = ['source', 'source_id', 'brand', 'is_coco', 'fuels', 'fuel_brands', 'amenities'];

const [input, output] = process.argv.slice(2);
if (!input || !output) {
  console.error('Usage: node slim-dataset.mjs <input.geojson[.gz]> <output.geojson.gz>');
  process.exit(1);
}

let raw = fs.readFileSync(input);
if (input.endsWith('.gz')) raw = zlib.gunzipSync(raw);
const collection = JSON.parse(raw.toString('utf8'));
if (!collection || !Array.isArray(collection.features)) {
  console.error('Input is not a GeoJSON FeatureCollection');
  process.exit(1);
}

// The bundled file has CNG merged in (merge-cng.mjs). Slimming it again would keep the CNG data
// but drop the markers merge-cng needs to undo it, so only the upstream file is accepted.
if (collection.features.some(f => f && f.properties && (f.properties.source === 'cng' || f.properties.cng_added))) {
  console.error('Input already contains merged CNG data. Use the upstream India Fuel Outlets file, then run merge-cng.mjs.');
  process.exit(1);
}

let skipped = 0;
const features = [];
for (const feature of collection.features) {
  const coords = feature && feature.geometry && feature.geometry.type === 'Point' && feature.geometry.coordinates;
  if (!Array.isArray(coords) || !Number.isFinite(coords[0]) || !Number.isFinite(coords[1])) {
    skipped++;
    continue;
  }
  const properties = {};
  for (const key of KEPT_PROPERTIES) {
    const value = feature.properties ? feature.properties[key] : undefined;
    if (value !== undefined && value !== null && !(Array.isArray(value) && value.length === 0)) {
      properties[key] = value;
    }
  }
  features.push({ type: 'Feature', geometry: { type: 'Point', coordinates: [coords[0], coords[1]] }, properties });
}

const json = JSON.stringify({ type: 'FeatureCollection', features });
fs.writeFileSync(output, zlib.gzipSync(json, { level: 9 }));
console.log(`Wrote ${features.length} outlets (${skipped} skipped) to ${output}: ` +
  `${(fs.statSync(output).size / 1048576).toFixed(2)} MB`);
