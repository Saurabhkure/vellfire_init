/**
 * Vellfire — Landing page geolocation handler
 */

/* ============================================================
   AUTOCOMPLETE — Photon OSM
   ============================================================ */

var acSelected = {
    source:      { label: null, latitude: null, longitude: null },
    destination: { label: null, latitude: null, longitude: null }
};

/** Developer log — browser console only. */
function uiLog(message, type) {
    if (type === 'error') console.warn('[AC] ' + message);
    else console.log('[AC] ' + message);
}

/** User-facing validation message in the Plan Route panel. */
function showRouteError(message) {
    var el = document.getElementById('routeError');
    if (!el) return;
    el.textContent = message;
    el.hidden = false;
}

function clearRouteError() {
    var el = document.getElementById('routeError');
    if (el) el.hidden = true;
}

function acFormatLabel(props) {
    var parts = [
        props.name,
        (props.housenumber && props.street) ? (props.housenumber + ' ' + props.street) : props.street,
        props.suburb || props.district,
        props.city || props.town || props.village,
        props.state,
        props.postcode,
        props.country
    ].filter(Boolean);
    var seen = [];
    parts.forEach(function(p) { if (seen.indexOf(p) === -1) seen.push(p); });
    return seen.join(', ');
}

function acCloseAll() {
    document.querySelectorAll('.ac-dropdown').forEach(function(el) {
        el.classList.remove('open');
        el.innerHTML = '';
        el.style.maxHeight = '';
    });
}

/* ── Keep the suggestion list on screen ──────────────────────────────────
   The route fields sit low on the page (and the phone keyboard covers the
   bottom half), so an open list is often cut off. When it doesn't fit, scroll
   the field to the top of the visible area — adding temporary room below the
   card if the page is too short to scroll that far — and size the list to the
   space that's actually visible. */
var AC_MAX_HEIGHT = 320;   // ≈ 5–6 suggestions
var AC_MIN_HEIGHT = 140;
var AC_TOP_GAP    = 16;    // space between the top of the screen and the field

/** Visible area in page-viewport coordinates; excludes the on-screen keyboard where supported. */
function acVisibleArea() {
    var vv = window.visualViewport;
    return vv ? { top: vv.offsetTop, bottom: vv.offsetTop + vv.height }
              : { top: 0, bottom: window.innerHeight };
}

function acMakeRoom(inputEl, dropdownEl) {
    var wrapper = inputEl.closest('.autocomplete-wrapper') || inputEl;
    var area    = acVisibleArea();
    var rect    = wrapper.getBoundingClientRect();
    var wanted  = Math.min(AC_MAX_HEIGHT, dropdownEl.scrollHeight);

    var fieldTop = rect.top;
    var shortBy  = wanted + 12 - (area.bottom - rect.bottom);
    if (shortBy > 0) {
        // Scroll only as far as the list needs, but never push the field above the top gap.
        var delta = Math.min(shortBy, rect.top - area.top - AC_TOP_GAP);
        if (delta > 0) {
            document.body.classList.add('ac-room');   // lets the page scroll even near its end
            window.scrollTo({ top: window.scrollY + delta, behavior: 'smooth' });
            fieldTop = rect.top - delta;
        }
    }
    var available = area.bottom - (fieldTop + rect.height) - 12;
    dropdownEl.style.maxHeight = Math.max(AC_MIN_HEIGHT, Math.min(AC_MAX_HEIGHT, available)) + 'px';
}

/** Removes the temporary room once the user is done with the suggestions. */
function acReleaseRoom() {
    document.body.classList.remove('ac-room');
}

// Phone keyboard opening/closing changes the visible height — refit any open list.
if (window.visualViewport) {
    window.visualViewport.addEventListener('resize', function() {
        var open = document.querySelector('.ac-dropdown.open');
        if (!open) return;
        var wrapper = open.closest('.autocomplete-wrapper');
        var rect = wrapper.getBoundingClientRect();
        var available = acVisibleArea().bottom - rect.bottom - 12;
        open.style.maxHeight = Math.max(AC_MIN_HEIGHT, Math.min(AC_MAX_HEIGHT, available)) + 'px';
    });
}

function acRender(features, inputEl, dropdownEl, field) {
    dropdownEl.innerHTML = '';
    if (!features || features.length === 0) {
        uiLog('[' + field + '] No results.', 'info');
        dropdownEl.classList.remove('open');
        return;
    }
    features.forEach(function(feature) {
        var props  = feature.properties;
        var lon    = feature.geometry.coordinates[0];
        var lat    = feature.geometry.coordinates[1];
        var label  = acFormatLabel(props);
        var li     = document.createElement('li');
        li.innerHTML = '<strong>' + (props.name || props.street || 'Location') + '</strong><small>' + label + '</small>';
        li.addEventListener('click', function() {
            inputEl.value = label;
            acSelected[field] = { label: label, latitude: lat, longitude: lon };
            clearRouteError();
            uiLog('[' + field + '] SELECTED: ' + label, 'select');
            uiLog('[' + field + '] lat=' + lat + '  lon=' + lon, 'select');
            acCloseAll();
            acReleaseRoom();
        });
        dropdownEl.appendChild(li);
    });
    dropdownEl.classList.add('open');
    acMakeRoom(inputEl, dropdownEl);
}

function acFetch(query, inputEl, dropdownEl, field, controller) {
    var url = 'https://photon.komoot.io/api/?q=' + encodeURIComponent(query) + '&limit=6&lang=en&lat=18.5529&lon=73.8797';
    uiLog('[' + field + '] Fetching: ' + url, 'fetch');
    fetch(url, { signal: controller.signal })
        .then(function(res) {
            if (!res.ok) throw new Error('HTTP ' + res.status);
            return res.json();
        })
        .then(function(data) {
            var features = data.features || [];
            uiLog('[' + field + '] Got ' + features.length + ' result(s)', 'ok');
            console.log('[AC][' + field + '] raw:', data);
            acRender(features, inputEl, dropdownEl, field);
        })
        .catch(function(err) {
            if (err.name === 'AbortError') {
                uiLog('[' + field + '] Aborted.', 'info');
                return;
            }
            uiLog('[' + field + '] ERROR: ' + err.message, 'error');
            console.error('[AC][' + field + ']', err);
        });
}

function acSetup(inputId, dropdownId, field) {
    var inputEl    = document.getElementById(inputId);
    var dropdownEl = document.getElementById(dropdownId);
    if (!inputEl || !dropdownEl) {
        uiLog('MISSING ELEMENT: ' + inputId + ' or ' + dropdownId, 'error');
        return;
    }
    uiLog('Ready: ' + field, 'ok');
    var timer = null;
    var ctrl  = null;
    inputEl.addEventListener('input', function() {
        var q = inputEl.value.trim();
        clearTimeout(timer);
        acSelected[field] = { label: null, latitude: null, longitude: null };
        if (q.length < 3) {
            acCloseAll();
            uiLog('[' + field + '] ' + q.length + ' chars — need 3+', 'info');
            return;
        }
        uiLog('[' + field + '] typing: "' + q + '"', 'info');
        timer = setTimeout(function() {
            if (ctrl) ctrl.abort();
            ctrl = new AbortController();
            acFetch(q, inputEl, dropdownEl, field, ctrl);
        }, 350);
    });
    inputEl.addEventListener('keydown', function(e) {
        if (e.key === 'Escape') { acCloseAll(); acReleaseRoom(); }
    });
}

document.addEventListener('click', function(e) {
    if (!e.target.closest('.autocomplete-wrapper')) { acCloseAll(); acReleaseRoom(); }
});

window.getRouteSelection = function() { return acSelected; };

// ── Find Fuel Station button ────────────────────────────────────────────────
document.getElementById('findFuelBtn') && document.getElementById('findFuelBtn')
    .addEventListener('click', function () {
        var src  = acSelected.source;
        var dest = acSelected.destination;

        if (!src.latitude || !src.longitude) {
            showRouteError('Please select a source location from the suggestions.');
            return;
        }
        if (!dest.latitude || !dest.longitude) {
            showRouteError('Please select a destination location from the suggestions.');
            return;
        }
        clearRouteError();

        uiLog('Submitting route search: ' + src.label + ' → ' + dest.label, 'ok');
        uiLog('src lat=' + src.latitude + ' lng=' + src.longitude, 'info');
        uiLog('dst lat=' + dest.latitude + ' lng=' + dest.longitude, 'info');

        // Drop a form left behind by a previously cancelled search.
        var stale = document.getElementById('routeSearchForm');
        if (stale) stale.remove();

        var form = document.createElement('form');
        form.id     = 'routeSearchForm';
        form.method = 'POST';
        form.action = '/search/route';

        function addField(name, value) {
            var input = document.createElement('input');
            input.type  = 'hidden';
            input.name  = name;
            input.value = value;
            form.appendChild(input);
        }

        addField('sourceLat', src.latitude);
        addField('sourceLng', src.longitude);
        addField('destLat',   dest.latitude);
        addField('destLng',   dest.longitude);

        document.body.appendChild(form);

        // Source coordinates are already known, so the location step is done up front.
        showProcessing();
        markLocationDone();
        submitWithProgress(form);
    });

/* ============================================================
   MODE TOGGLE — Use Current Location / Plan Route
   ============================================================ */

var sourceAutoFillTried = false;

function setMode(mode) {
    document.querySelectorAll('.mode-tab').forEach(function(tab) {
        var isActive = tab.getAttribute('data-mode') === mode;
        tab.classList.toggle('active', isActive);
        tab.setAttribute('aria-selected', isActive ? 'true' : 'false');
        var panel = document.getElementById(tab.getAttribute('aria-controls'));
        if (panel) panel.hidden = !isActive;
    });
    acCloseAll();
    acReleaseRoom();
    if (mode === 'route') autoFillSourceWithCurrentLocation();
}

document.querySelectorAll('.mode-tab').forEach(function(tab) {
    tab.addEventListener('click', function() { setMode(tab.getAttribute('data-mode')); });
});

/* ============================================================
   SOURCE AUTO-FILL — browser location + Photon reverse geocode
   ============================================================ */

function acReverseCity(lat, lon) {
    var url = 'https://photon.komoot.io/reverse?lat=' + encodeURIComponent(lat) +
              '&lon=' + encodeURIComponent(lon) + '&lang=en';
    uiLog('[source] Reverse geocoding: ' + url, 'fetch');
    return fetch(url)
        .then(function(res) {
            if (!res.ok) throw new Error('HTTP ' + res.status);
            return res.json();
        })
        .then(function(data) {
            var props = (data.features && data.features[0] && data.features[0].properties) || {};
            return props.city || props.town || props.village || props.district || props.state || null;
        });
}

function autoFillSourceWithCurrentLocation() {
    var inputEl = document.getElementById('sourceInput');
    if (sourceAutoFillTried || !inputEl || inputEl.value.trim() !== '') return;
    sourceAutoFillTried = true;

    if (!navigator.geolocation) {
        uiLog('[source] Geolocation not supported — enter source manually.', 'error');
        return;
    }

    var originalPlaceholder = inputEl.placeholder;
    inputEl.placeholder = 'Detecting current location…';
    uiLog('[source] Requesting current location...', 'info');

    navigator.geolocation.getCurrentPosition(
        function onSuccess(position) {
            var lat = position.coords.latitude;
            var lon = position.coords.longitude;
            inputEl.placeholder = originalPlaceholder;

            if (lat < -90 || lat > 90 || lon < -180 || lon > 180) {
                uiLog('[source] Invalid coordinates from browser — enter source manually.', 'error');
                return;
            }

            function applyLabel(label) {
                // Don't overwrite anything the user typed while we were waiting.
                if (inputEl.value.trim() !== '') {
                    uiLog('[source] User already typed a source — skipping auto-fill.', 'info');
                    return;
                }
                inputEl.value = label;
                acSelected.source = { label: label, latitude: lat, longitude: lon };
                uiLog('[source] AUTO-FILLED: ' + label, 'select');
                uiLog('[source] lat=' + lat + '  lon=' + lon, 'select');
            }

            acReverseCity(lat, lon)
                .then(function(city) {
                    applyLabel(city ? 'Current Location (' + city + ')' : 'Current Location');
                })
                .catch(function(err) {
                    uiLog('[source] Reverse geocode failed: ' + err.message, 'error');
                    console.error('[AC][source] reverse', err);
                    applyLabel('Current Location');
                });
        },
        function onError(err) {
            inputEl.placeholder = originalPlaceholder;
            var reason = err.code === err.PERMISSION_DENIED ? 'permission denied'
                       : err.code === err.TIMEOUT ? 'timed out'
                       : 'unavailable';
            uiLog('[source] Current location ' + reason + ' — enter source manually.', 'error');
        },
        { enableHighAccuracy: true, timeout: 12000, maximumAge: 60000 }
    );
}

uiLog('JS loaded — initializing autocomplete...', 'ok');
acSetup('sourceInput',      'sourceSuggestions',      'source');
acSetup('destinationInput', 'destinationSuggestions', 'destination');

function requestLocation() {
    var locationError = document.getElementById('jsLocationError');
    if (locationError) locationError.style.display = 'none';

    showProcessing();

    if (!navigator.geolocation) {
        showLocationError('Your browser does not support geolocation. Please use a modern browser.');
        return;
    }

    navigator.geolocation.getCurrentPosition(
        function onSuccess(position) {
            // User pressed Cancel while we were waiting for the browser.
            if (processing.cancelled) return;

            var lat = position.coords.latitude;
            var lng = position.coords.longitude;

            if (lat < -90 || lat > 90 || lng < -180 || lng > 180) {
                showLocationError('Your browser returned invalid coordinates. Please try again.');
                return;
            }

            document.getElementById('latInput').value = lat;
            document.getElementById('lngInput').value = lng;
            markLocationDone();
            submitWithProgress(document.getElementById('searchForm'));
        },
        function onError(err) {
            if (processing.cancelled) return;
            switch (err.code) {
                case err.PERMISSION_DENIED:
                    showLocationError(
                        'Location permission was denied. ' +
                        'Please enable location access in your browser settings and try again.'
                    );
                    break;
                case err.POSITION_UNAVAILABLE:
                    showLocationError('Your location could not be determined. Please try again.');
                    break;
                case err.TIMEOUT:
                    showLocationError('Location request timed out. Please try again.');
                    break;
                default:
                    showLocationError('An unexpected error occurred while detecting your location.');
            }
        },
        {
            enableHighAccuracy: true,
            timeout: 12000,
            maximumAge: 0
        }
    );
}

function showLocationError(message) {
    var locationError = document.getElementById('jsLocationError');

    hideProcessing();
    if (locationError) {
        locationError.textContent = message;
        locationError.style.display = 'block';
    }
}

/* ============================================================
   PROCESSING OVERLAY
   The search is one synchronous POST, so steps after "Getting
   your location" advance on a timer while the browser waits for
   the results page. The last step holds until the response lands.
   ============================================================ */

var PROCESSING_SLOW_AFTER_MS = 20000;

// Timeline after the form is submitted: [delay ms, step, state, progress %]
var PROCESSING_TIMELINE = [
    [0,    'search', 'active', 40],
    [2500, 'search', 'done',   50],
    [2500, 'open',   'active', 65],
    [5500, 'open',   'done',   75],
    [5500, 'almost', 'active', 90]
];

var processing = { timers: [], cancelled: false };

function setProcessingStep(step, state) {
    var el = document.querySelector('.processing-step[data-step="' + step + '"]');
    if (!el) return;
    el.classList.toggle('is-active', state === 'active');
    el.classList.toggle('is-done',   state === 'done');
}

function setProcessingProgress(percent) {
    var fill  = document.getElementById('progressFill');
    var track = document.getElementById('progressTrack');
    if (fill)  fill.style.width = percent + '%';
    if (track) track.setAttribute('aria-valuenow', String(percent));
}

function clearProcessingTimers() {
    processing.timers.forEach(clearTimeout);
    processing.timers = [];
}

function showProcessing() {
    var overlay = document.getElementById('processingOverlay');
    var slow    = document.getElementById('processingSlow');
    if (!overlay) return;

    clearProcessingTimers();
    processing.cancelled = false;
    document.querySelectorAll('.processing-step').forEach(function(el) {
        el.classList.remove('is-active', 'is-done');
    });
    if (slow) slow.hidden = true;
    setProcessingProgress(0);

    overlay.hidden = false;
    document.body.classList.add('processing-open');
    setProcessingStep('location', 'active');
    setProcessingProgress(10);

    processing.timers.push(setTimeout(function() {
        if (slow) slow.hidden = false;
        var cancelBtn = document.getElementById('processingCancel');
        if (cancelBtn) cancelBtn.focus();
    }, PROCESSING_SLOW_AFTER_MS));
}

function markLocationDone() {
    setProcessingStep('location', 'done');
    setProcessingProgress(25);
}

function submitWithProgress(form) {
    PROCESSING_TIMELINE.forEach(function(entry) {
        processing.timers.push(setTimeout(function() {
            setProcessingStep(entry[1], entry[2]);
            setProcessingProgress(entry[3]);
        }, entry[0]));
    });
    form.submit();
}

function hideProcessing() {
    var overlay = document.getElementById('processingOverlay');
    clearProcessingTimers();
    if (overlay) overlay.hidden = true;
    document.body.classList.remove('processing-open');
}

function cancelProcessing() {
    processing.cancelled = true;
    // Abort the pending results-page navigation, if the form was already submitted.
    window.stop();
    hideProcessing();
    uiLog('Search cancelled by user.', 'info');
}

document.getElementById('processingCancel') && document.getElementById('processingCancel')
    .addEventListener('click', cancelProcessing);

// Coming "Back" from the results page can restore this page from the
// back-forward cache with the overlay still showing — reset it.
window.addEventListener('pageshow', function(e) {
    if (e.persisted) hideProcessing();
});
