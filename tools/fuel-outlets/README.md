# Fuel outlet dataset

`src/main/resources/fuel-outlets/fuel_outlets_india.geojson.gz` is loaded into memory at startup
(`FuelOutletConfig`) and used to add fuel types and amenities to Google Places results.

It is built from two inputs:

| Input | What it gives | How often it changes | Script |
|---|---|---|---|
| India Fuel Outlets dataset | ~86k IOCL/BPCL/HPCL/Jio-bp outlets with fuels and amenities | Rarely | `slim-dataset.mjs` |
| CNG stations file (`stations.json`) | ~7k CNG stations across India | Daily — we merge it **weekly** | `merge-cng.mjs` |

Requires Node.js 18 or newer. Nothing to install.

## Weekly CNG update (the usual job)

1. Download the latest `stations.json`. Keep it outside the repo; it is not committed.
2. From the repository root, preview the merge:

   ```sh
   node tools/fuel-outlets/merge-cng.mjs <path>/stations.json --dry-run
   ```

3. Check the report (see "Reading the report" below). If it looks normal, run it for real:

   ```sh
   node tools/fuel-outlets/merge-cng.mjs <path>/stations.json
   ```

   This rewrites `src/main/resources/fuel-outlets/fuel_outlets_india.geojson.gz` in place.
4. Run the tests:

   ```sh
   node --test tools/fuel-outlets/merge-cng.test.mjs
   mvn test
   ```

5. Start the app and check the startup log. It should load ~88k outlets with `0 skipped`:

   ```
   Loaded 88348 fuel outlets (0 skipped) into ... grid cells from class path resource [fuel-outlets/...]
   ```

6. Commit the updated `.gz` on its own, e.g. `Update CNG stations (2026-12-17)`, and deploy.

Each run first removes the previous merge, then merges again. Re-running it, or running it on an
already-merged file, is always safe. The same input always gives a byte-identical file, so if
`git status` shows no change, the CNG data didn't change.

### Reading the report

```
CNG file:          stations.json
  records          7393      ← stations in the file
  usable           7072      ← after removing invalid, duplicate and excluded records
  invalid          0         ← missing id/source, or coordinates outside India
  duplicate ids    0
  excluded sources 321 {...} ← see "Excluded sources"
Dataset:
  retail outlets   86485     ← the oil-company outlets; should stay the same week to week
  previous merge   6760      ← CNG records from last week's merge
Merge:
  already had CNG  312       ← outlet already listed CNG, nothing changed
  outlets tagged   4897      ← `cng` added to an existing outlet
  CNG-only added   1863      ← no outlet close enough; added as a standalone CNG record
  by source        {...}     ← the same counts per CNG source
```

Things worth a second look:
- `invalid` or `duplicate ids` jumps from ~0 → the file format may have changed.
- A new value shows up in `by source` → decide whether to trust it (see "Excluded sources").
- `retail outlets` changed without you regenerating the base dataset → something is wrong; restore
  the file from git.

### Safety checks

- **Count drop.** If the number of CNG records falls by more than 30% compared with last week, the
  script stops without writing anything. This usually means a truncated or broken download.
  If the drop is real, rerun with `--force`.
- **Atomic write.** The file is written to `*.tmp` and then renamed, so a crash never leaves a
  half-written dataset.
- **Undo.** `git checkout -- src/main/resources/fuel-outlets/fuel_outlets_india.geojson.gz`.

### Options

| Option | Default | Meaning |
|---|---|---|
| `--dry-run` | off | Print the report, write nothing |
| `--out <file>` | — | Write to another file instead of overwriting the bundled one |
| `--dataset <file>` | bundled file | Dataset to merge into |
| `--tag-radius <m>` | 50 | Max distance from a CNG station to an outlet to tag that outlet |
| `--ambiguity-margin <m>` | 15 | If the second-nearest outlet is within this many metres of the nearest, don't tag either one (we can't tell which pump it is) and add a CNG-only record instead |
| `--exclude-sources <list>` | `osm,osm_allstations,nominatim_grid,cgd_inferred` | CNG sources to leave out |
| `--max-drop <fraction>` | 0.3 | Count-drop limit, see "Safety checks" |
| `--force` | off | Skip the count-drop check |

### Excluded sources

Left out by default:
- `osm`, `osm_allstations`, `nominatim_grid`: OpenStreetMap data under the **ODbL** licence, which
  has share-alike terms. These must not be mixed into the CC BY dataset without a licence review.
- `cgd_inferred`: locations guessed from city gas networks, not confirmed stations.

If the CNG file gains a new `source`, it is **included** by default. Check where it comes from and
add it to `--exclude-sources` if it isn't suitable.

## What the merge writes

The fields kept from the CNG file are coordinates, `id` and `source`. `name`, `city`, `address`
and `operator` are dropped.

- **Tagged outlet:** `cng` is appended to `fuels`, plus
  `cng_added: true`, `cng_source` (e.g. `mngl`) and `cng_id` (the station's id in the CNG file).
- **CNG-only record:** `source: "cng"`, `source_id: "cng-<id>"`, `fuels: ["cng"]`, `cng_source`.

`cng_added` and `source: "cng"` are how the next run finds and removes the previous merge.
Don't edit them by hand.

## How the app uses it

`FuelOutletMatcher` matches each Google place against retail outlets first, exactly as before.
Only when no retail outlet matches does it use the nearest CNG-only record within
`app.outlets.match-radius-cng-meters` (default 50 m), for any brand, with confidence `LIKELY`.
Such cards show a "CNG" chip and the note "Other fuels not known".

## Regenerating the base dataset (rare)

Only needed when the India Fuel Outlets dataset itself is updated.

```sh
node tools/fuel-outlets/slim-dataset.mjs <path>/data/fuel_outlets_india.geojson.gz \
     src/main/resources/fuel-outlets/fuel_outlets_india.geojson.gz
node tools/fuel-outlets/merge-cng.mjs <path>/stations.json
```

**Always run `merge-cng.mjs` straight after**, because slimming produces a file without CNG data.
`slim-dataset.mjs` refuses an input that already contains merged CNG data, so only the upstream
file can be used as its input. Expect the `--max-drop` check to pass here: it compares with
the previous merge, and a freshly slimmed file has none.

Kept properties: `source`, `source_id`, `brand`, `is_coco`, `fuels`, `fuel_brands`, `amenities`.
Everything else is dropped, including `operator` (dealer personal names) and `address`.

## Sources and licences

- India Fuel Outlets dataset (Indian Oil, Bharat Petroleum, Hindustan Petroleum, Jio-bp),
  <https://github.com/bertythomas/india-fuel-stations>, licensed **CC BY 4.0**.
  The bundled file is an adapted subset.
- CNG stations: compiled from public CNG station lists (GAIL, MNGL, IGL/MGL, Adani Total Gas) and
  the `all_india_fuel` source. **Licence terms for these sources have not been confirmed** — check
  them before relying on the data commercially.

The results page footer shows the attribution for both. Update it if the sources change.
