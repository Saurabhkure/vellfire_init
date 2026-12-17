// Merges a CNG stations file into the bundled fuel outlet dataset.
//
// Usage:
//   node tools/fuel-outlets/merge-cng.mjs <stations.json> [options]
//
// Options:
//   --dataset <file>          Dataset to merge into, rewritten in place unless --out is given
//                             (default: src/main/resources/fuel-outlets/fuel_outlets_india.geojson.gz)
//   --out <file>              Write the result here instead of overwriting --dataset
//   --tag-radius <m>          Max distance to tag an existing outlet as offering CNG (default: 50)
//   --ambiguity-margin <m>    Skip tagging when the second-nearest outlet is within this many metres
//                             of the nearest one — we can't tell which pump it is (default: 15)
//   --exclude-sources <list>  Comma-separated CNG `source` values to leave out
//                             (default: see DEFAULT_EXCLUDED_SOURCES)
//   --max-drop <fraction>     Abort if the CNG station count falls by more than this fraction compared
//                             with the previous merge, e.g. after a truncated download (default: 0.3)
//   --force                   Ignore the --max-drop check
//   --dry-run                 Print the report without writing anything
//
// Each run first undoes the previous merge (removes CNG-only records and the CNG tags it added),
// then merges again. Running it twice with the same input gives a byte-identical file.
//
// What a merge does with each CNG station:
//   - nearest outlet within --tag-radius already lists CNG  → counted as confirmed, nothing changes
//   - nearest outlet within --tag-radius without CNG        → `cng` added to that outlet's fuels
//   - nothing in range, or two outlets equally close        → added as a CNG-only record
//
// Only coordinates, the station id and its source are kept. `name`, `city`, `address` and
// `operator` are dropped.
import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';
import { fileURLToPath } from 'node:url';

export const CNG_ONLY_SOURCE = 'cng';
export const CNG_TOKEN = 'cng';

// OSM-derived sources are ODbL (share-alike) and cannot be mixed into the CC BY dataset without a
// licence review. cgd_inferred and nominatim_grid are guessed locations rather than confirmed stations.
export const DEFAULT_EXCLUDED_SOURCES = ['osm', 'osm_allstations', 'nominatim_grid', 'cgd_inferred'];

const DEFAULT_DATASET = 'src/main/resources/fuel-outlets/fuel_outlets_india.geojson.gz';

// India's bounding box with a margin; anything outside is a bad coordinate.
const INDIA_BOUNDS = { minLat: 6, maxLat: 38, minLng: 68, maxLng: 98 };
const CELL_DEGREES = 0.01;
const EARTH_RADIUS_METERS = 6_371_000;

// ---- Input ----

/**
 * Validates the raw CNG file. Returns the usable stations plus counts of what was dropped.
 * A station needs a non-blank string id, a source and finite coordinates inside India.
 */
export function parseCngStations(records, excludedSources) {
  if (!Array.isArray(records)) throw new Error('CNG file must be a JSON array of stations');
  const excluded = new Set(excludedSources);
  const seen = new Set();
  const stations = [];
  const dropped = { invalid: 0, duplicate: 0, excludedSource: 0 };
  const excludedBySource = {};

  for (const r of records) {
    const id = r && typeof r.id === 'string' ? r.id.trim() : '';
    const source = r && typeof r.source === 'string' ? r.source.trim() : '';
    const lat = r ? r.latitude : undefined;
    const lng = r ? r.longitude : undefined;
    if (!id || !source || !Number.isFinite(lat) || !Number.isFinite(lng)
        || lat < INDIA_BOUNDS.minLat || lat > INDIA_BOUNDS.maxLat
        || lng < INDIA_BOUNDS.minLng || lng > INDIA_BOUNDS.maxLng) {
      dropped.invalid++;
      continue;
    }
    if (excluded.has(source)) {
      dropped.excludedSource++;
      excludedBySource[source] = (excludedBySource[source] || 0) + 1;
      continue;
    }
    if (seen.has(id)) {
      dropped.duplicate++;
      continue;
    }
    seen.add(id);
    stations.push({ id, source, lat, lng });
  }
  // Stable order so the output doesn't depend on the order of the input file.
  stations.sort((a, b) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0));
  return { stations, dropped, excludedBySource };
}

// ---- Undo a previous merge ----

/**
 * Removes everything an earlier merge added: CNG-only records, and the `cng` token on outlets
 * that were tagged (marked with `cng_added`). Returns the clean features and the previous CNG count.
 */
export function unmerge(features) {
  const clean = [];
  let previousCngCount = 0;
  for (const feature of features) {
    const p = feature.properties || {};
    if (p.source === CNG_ONLY_SOURCE) {
      previousCngCount++;
      continue;
    }
    if (p.cng_added === true) {
      previousCngCount++;
      const properties = { ...p };
      properties.fuels = (properties.fuels || []).filter(f => f !== CNG_TOKEN);
      if (properties.fuels.length === 0) delete properties.fuels;
      delete properties.cng_added;
      delete properties.cng_source;
      delete properties.cng_id;
      clean.push({ ...feature, properties });
      continue;
    }
    clean.push(feature);
  }
  return { features: clean, previousCngCount };
}

// ---- Merge ----

export function haversineMeters(lat1, lng1, lat2, lng2) {
  const r = Math.PI / 180;
  const h = Math.sin((lat2 - lat1) * r / 2) ** 2
    + Math.cos(lat1 * r) * Math.cos(lat2 * r) * Math.sin((lng2 - lng1) * r / 2) ** 2;
  return 2 * EARTH_RADIUS_METERS * Math.asin(Math.sqrt(h));
}

const cellIndex = degrees => Math.floor(degrees / CELL_DEGREES);

function buildGrid(features) {
  const grid = new Map();
  features.forEach((feature, i) => {
    const [lng, lat] = feature.geometry.coordinates;
    const key = `${cellIndex(lat)}:${cellIndex(lng)}`;
    if (!grid.has(key)) grid.set(key, []);
    grid.get(key).push(i);
  });
  return grid;
}

/** Indexes of the two nearest outlets (nearest first) among the point's cell and its 8 neighbours. */
function twoNearest(grid, features, lat, lng) {
  let best = null;
  let second = null;
  const latIdx = cellIndex(lat);
  const lngIdx = cellIndex(lng);
  for (let dLat = -1; dLat <= 1; dLat++) {
    for (let dLng = -1; dLng <= 1; dLng++) {
      for (const i of grid.get(`${latIdx + dLat}:${lngIdx + dLng}`) || []) {
        const [oLng, oLat] = features[i].geometry.coordinates;
        const d = haversineMeters(lat, lng, oLat, oLng);
        if (!best || d < best.d) {
          second = best;
          best = { i, d };
        } else if (!second || d < second.d) {
          second = { i, d };
        }
      }
    }
  }
  return { best, second };
}

/**
 * Merges CNG stations into clean (un-merged) features. Does not modify its inputs.
 * Returns the merged features and a report of what happened.
 */
export function merge(cleanFeatures, stations, { tagRadius = 50, ambiguityMargin = 15 } = {}) {
  const features = cleanFeatures.slice();
  const grid = buildGrid(cleanFeatures);
  const tagged = new Map();   // outlet index -> CNG station that tagged it
  const added = [];
  const report = { confirmed: 0, tagged: 0, alreadyTagged: 0, ambiguous: 0, added: 0, bySource: {} };

  for (const station of stations) {
    const bySource = report.bySource[station.source] ??= { stations: 0, confirmed: 0, tagged: 0, added: 0 };
    bySource.stations++;

    const { best, second } = twoNearest(grid, cleanFeatures, station.lat, station.lng);
    const inRange = best && best.d <= tagRadius;
    const ambiguous = inRange && second && second.d <= tagRadius && second.d - best.d < ambiguityMargin;

    if (inRange && !ambiguous) {
      const fuels = cleanFeatures[best.i].properties.fuels || [];
      if (fuels.includes(CNG_TOKEN)) {
        report.confirmed++;
        bySource.confirmed++;
      } else if (tagged.has(best.i)) {
        // Two CNG stations resolved to the same outlet; one tag is enough.
        report.alreadyTagged++;
        bySource.tagged++;
      } else {
        tagged.set(best.i, station);
        report.tagged++;
        bySource.tagged++;
      }
      continue;
    }

    if (ambiguous) report.ambiguous++;
    added.push({
      type: 'Feature',
      geometry: { type: 'Point', coordinates: [station.lng, station.lat] },
      properties: {
        source: CNG_ONLY_SOURCE,
        source_id: `cng-${station.id}`,
        fuels: [CNG_TOKEN],
        cng_source: station.source,
      },
    });
    report.added++;
    bySource.added++;
  }

  for (const [i, station] of tagged) {
    const p = cleanFeatures[i].properties;
    features[i] = {
      ...cleanFeatures[i],
      properties: {
        ...p,
        fuels: [...(p.fuels || []), CNG_TOKEN],
        cng_added: true,
        cng_source: station.source,
        cng_id: station.id,
      },
    };
  }
  return { features: features.concat(added), report };
}

// ---- Files ----

export function readDataset(file) {
  let raw = fs.readFileSync(file);
  if (file.endsWith('.gz')) raw = zlib.gunzipSync(raw);
  const collection = JSON.parse(raw.toString('utf8'));
  if (!collection || !Array.isArray(collection.features)) {
    throw new Error(`${file} is not a GeoJSON FeatureCollection`);
  }
  return collection.features;
}

export function writeDataset(file, features) {
  const json = JSON.stringify({ type: 'FeatureCollection', features });
  const data = file.endsWith('.gz') ? zlib.gzipSync(json, { level: 9 }) : json;
  // Write to a temp file first so a failed run never leaves a half-written dataset behind.
  const tmp = `${file}.tmp`;
  fs.writeFileSync(tmp, data);
  fs.renameSync(tmp, file);
}

function parseArgs(argv) {
  const opts = {
    dataset: DEFAULT_DATASET,
    out: null,
    tagRadius: 50,
    ambiguityMargin: 15,
    excludeSources: DEFAULT_EXCLUDED_SOURCES,
    maxDrop: 0.3,
    force: false,
    dryRun: false,
  };
  const positional = [];
  const number = (name, value) => {
    const n = Number(value);
    if (!Number.isFinite(n) || n < 0) throw new Error(`${name} needs a non-negative number, got "${value}"`);
    return n;
  };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    const next = () => {
      if (i + 1 >= argv.length) throw new Error(`${arg} needs a value`);
      return argv[++i];
    };
    switch (arg) {
      case '--dataset': opts.dataset = next(); break;
      case '--out': opts.out = next(); break;
      case '--tag-radius': opts.tagRadius = number(arg, next()); break;
      case '--ambiguity-margin': opts.ambiguityMargin = number(arg, next()); break;
      case '--exclude-sources': opts.excludeSources = next().split(',').map(s => s.trim()).filter(Boolean); break;
      case '--max-drop': opts.maxDrop = number(arg, next()); break;
      case '--force': opts.force = true; break;
      case '--dry-run': opts.dryRun = true; break;
      default:
        if (arg.startsWith('--')) throw new Error(`Unknown option ${arg}`);
        positional.push(arg);
    }
  }
  if (positional.length !== 1) throw new Error('Expected exactly one input: the CNG stations JSON file');
  opts.input = positional[0];
  return opts;
}

function main() {
  const opts = parseArgs(process.argv.slice(2));

  const records = JSON.parse(fs.readFileSync(opts.input, 'utf8'));
  const { stations, dropped, excludedBySource } = parseCngStations(records, opts.excludeSources);
  const { features: clean, previousCngCount } = unmerge(readDataset(opts.dataset));
  const { features, report } = merge(clean, stations, opts);

  const newCngCount = report.tagged + report.added;
  console.log(`CNG file:          ${opts.input}`);
  console.log(`  records          ${Array.isArray(records) ? records.length : 0}`);
  console.log(`  usable           ${stations.length}`);
  console.log(`  invalid          ${dropped.invalid}`);
  console.log(`  duplicate ids    ${dropped.duplicate}`);
  console.log(`  excluded sources ${dropped.excludedSource} ${JSON.stringify(excludedBySource)}`);
  console.log(`Dataset:           ${opts.dataset}`);
  console.log(`  retail outlets   ${clean.length}`);
  console.log(`  previous merge   ${previousCngCount} CNG records (tags + CNG-only)`);
  console.log('Merge:');
  console.log(`  already had CNG  ${report.confirmed}`);
  console.log(`  outlets tagged   ${report.tagged} (+${report.alreadyTagged} stations on an already-tagged outlet)`);
  console.log(`  CNG-only added   ${report.added} (${report.ambiguous} of them because two outlets were equally close)`);
  console.log('  by source        ' + JSON.stringify(report.bySource));

  if (previousCngCount > 0 && newCngCount < previousCngCount * (1 - opts.maxDrop) && !opts.force) {
    throw new Error(`CNG records fell from ${previousCngCount} to ${newCngCount} (more than ${opts.maxDrop * 100}%). ` +
      'Check the input file; rerun with --force if the drop is expected.');
  }

  if (opts.dryRun) {
    console.log('Dry run: nothing written.');
    return;
  }
  const output = opts.out || opts.dataset;
  writeDataset(output, features);
  console.log(`Wrote ${features.length} features to ${output}: ${(fs.statSync(output).size / 1048576).toFixed(2)} MB`);
}

// Run main() only when executed directly, not when imported by the tests. Windows paths are
// case-insensitive (c:\ vs C:\), so compare them that way there.
const normalize = p => (process.platform === 'win32' ? path.resolve(p).toLowerCase() : path.resolve(p));
if (process.argv[1] && normalize(process.argv[1]) === normalize(fileURLToPath(import.meta.url))) {
  try {
    main();
  } catch (err) {
    console.error(`merge-cng failed: ${err.message}`);
    process.exit(1);
  }
}
