// Run with: node --test tools/fuel-outlets/merge-cng.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { parseCngStations, unmerge, merge, CNG_ONLY_SOURCE } from './merge-cng.mjs';

const LAT = 18.5;
const LNG = 73.9;
const METER = 1 / 111_195;   // degrees of latitude per metre

const outlet = (id, metersNorth, fuels) => ({
  type: 'Feature',
  geometry: { type: 'Point', coordinates: [LNG, LAT + metersNorth * METER] },
  properties: { source: 'iocl', source_id: id, ...(fuels ? { fuels } : {}) },
});

const cng = (id, metersNorth, source = 'mngl') => ({ id, source, lat: LAT + metersNorth * METER, lng: LNG });

test('tags the nearest outlet without CNG', () => {
  const { features, report } = merge([outlet('A', 0, ['petrol'])], [cng('c1', 30)]);

  assert.equal(report.tagged, 1);
  assert.deepEqual(features[0].properties.fuels, ['petrol', 'cng']);
  assert.equal(features[0].properties.cng_added, true);
  assert.equal(features[0].properties.cng_source, 'mngl');
  assert.equal(features.length, 1);
});

test('outlet that already lists CNG is left unchanged', () => {
  const original = outlet('A', 0, ['petrol', 'cng']);
  const { features, report } = merge([original], [cng('c1', 10)]);

  assert.equal(report.confirmed, 1);
  assert.deepEqual(features[0], original);
});

test('station beyond the tag radius becomes a CNG-only record', () => {
  const { features, report } = merge([outlet('A', 0, ['petrol'])], [cng('c1', 80)], { tagRadius: 50 });

  assert.equal(report.added, 1);
  assert.deepEqual(features[0].properties.fuels, ['petrol']);
  assert.equal(features[1].properties.source, CNG_ONLY_SOURCE);
  assert.equal(features[1].properties.source_id, 'cng-c1');
  assert.deepEqual(features[1].properties.fuels, ['cng']);
});

test('two equally close outlets are not tagged', () => {
  const { features, report } = merge(
    [outlet('A', 20, ['petrol']), outlet('B', -25, ['diesel'])], [cng('c1', 0)], { ambiguityMargin: 15 });

  assert.equal(report.ambiguous, 1);
  assert.equal(report.tagged, 0);
  assert.deepEqual(features[0].properties.fuels, ['petrol']);
  assert.deepEqual(features[1].properties.fuels, ['diesel']);
  assert.equal(features[2].properties.source, CNG_ONLY_SOURCE);
});

test('a clearly nearer outlet is tagged even with another one in range', () => {
  const { features, report } = merge(
    [outlet('A', 5, ['petrol']), outlet('B', -45, ['diesel'])], [cng('c1', 0)], { ambiguityMargin: 15 });

  assert.equal(report.tagged, 1);
  assert.deepEqual(features[0].properties.fuels, ['petrol', 'cng']);
});

test('unmerge restores the original dataset exactly', () => {
  const clean = [outlet('A', 0, ['petrol']), outlet('B', 5000), outlet('C', 9000, ['cng'])];
  const stations = [cng('c1', 10), cng('c2', 5010), cng('c3', 9000), cng('c4', 20000)];
  const once = merge(clean, stations).features;

  const { features: restored, previousCngCount } = unmerge(once);

  assert.deepEqual(restored, clean);
  assert.equal(previousCngCount, 3, 'two tags + one CNG-only record');
});

test('merging an already merged dataset gives the same result', () => {
  const clean = [outlet('A', 0, ['petrol']), outlet('B', 5000)];
  const stations = [cng('c1', 10), cng('c2', 20000)];
  const once = merge(clean, stations).features;

  const twice = merge(unmerge(once).features, stations).features;

  assert.equal(JSON.stringify(twice), JSON.stringify(once));
});

test('input validation drops bad, duplicate and excluded records', () => {
  const records = [
    { id: 'b', source: 'mngl', latitude: 18.5, longitude: 73.9 },
    { id: 'a', source: 'gail_pdf', latitude: 19.1, longitude: 72.8 },
    { id: 'a', source: 'gail_pdf', latitude: 19.1, longitude: 72.8 },
    { id: 'x', source: 'osm', latitude: 19.1, longitude: 72.8 },
    { id: 'y', source: 'mngl', latitude: 51.5, longitude: -0.1 },
    { id: '', source: 'mngl', latitude: 18.5, longitude: 73.9 },
    { id: 'z', source: 'mngl', latitude: '18.5', longitude: 73.9 },
    null,
  ];

  const { stations, dropped, excludedBySource } = parseCngStations(records, ['osm']);

  assert.deepEqual(stations.map(s => s.id), ['a', 'b'], 'sorted by id');
  assert.deepEqual(dropped, { invalid: 4, duplicate: 1, excludedSource: 1 });
  assert.deepEqual(excludedBySource, { osm: 1 });
  assert.deepEqual(Object.keys(stations[0]).sort(), ['id', 'lat', 'lng', 'source'], 'name/address/operator dropped');
});

test('input that is not an array is rejected', () => {
  assert.throws(() => parseCngStations({ stations: [] }, []), /JSON array/);
});
