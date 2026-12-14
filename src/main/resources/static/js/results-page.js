/**
 * results-page.js
 * Results screen: sorting, header locality, and the draggable bottom sheet (mobile).
 */

/* ── Sorting / filtering ───────────────────────────────────────────────── */
function sortStations(mode) {
    var list = document.getElementById('stationList');
    if (!list) return;
    var cards = Array.from(list.querySelectorAll('.station-card'));
    var countEl = document.getElementById('visibleCount');

    if (mode === 'open') {
        var visibleCount = 0;
        cards.forEach(function(card) {
            var show = card.dataset.open === '1';
            card.style.display = show ? '' : 'none';
            if (show) visibleCount++;
        });
        if (countEl) countEl.textContent = visibleCount;
        return;
    }

    cards.forEach(function(card) { card.style.display = ''; });
    if (countEl) countEl.textContent = cards.length;

    cards.sort(function(a, b) {
        if (mode === 'nearest') return parseInt(a.dataset.distance) - parseInt(b.dataset.distance);
        if (mode === 'fastest') return parseInt(a.dataset.duration)  - parseInt(b.dataset.duration);
        if (mode === 'rating')  return parseFloat(b.dataset.rating)  - parseFloat(a.dataset.rating);
        return 0;
    });

    cards.forEach(function(card) { list.appendChild(card); });
}

var sortSelectEl = document.getElementById('sortSelect');
if (sortSelectEl) {
    sortSelectEl.addEventListener('change', function() { sortStations(sortSelectEl.value); });
}

/* ── Header locality (Photon reverse geocode, nearby mode only) ────────── */
(function() {
    var el = document.getElementById('headerLocality');
    if (!el || window.SEARCH_MODE === 'route' || !window.USER_LAT || !window.USER_LNG) return;

    var url = 'https://photon.komoot.io/reverse?lat=' + encodeURIComponent(window.USER_LAT) +
              '&lon=' + encodeURIComponent(window.USER_LNG) + '&lang=en';
    fetch(url)
        .then(function(res) {
            if (!res.ok) throw new Error('HTTP ' + res.status);
            return res.json();
        })
        .then(function(data) {
            var p = (data.features && data.features[0] && data.features[0].properties) || {};
            var locality = p.district || p.suburb || p.locality || p.city || p.town || p.village;
            if (locality) el.textContent = locality;
        })
        .catch(function(err) {
            // Keep the default "Your location" label.
            console.warn('Locality lookup failed:', err.message);
        });
})();

/* ── Bottom sheet (mobile only) ────────────────────────────────────────── */
var resultsSheet = (function() {
    var MOBILE_QUERY = window.matchMedia('(max-width: 767px)');
    var sheet   = document.getElementById('resultsSheet');
    var handle  = document.getElementById('sheetHandle');
    var grip    = document.getElementById('sheetGrip');
    var header  = document.getElementById('resultsHeader');

    var noop = { isActive: function() { return false; }, visibleHeight: function() { return 0; },
                 ensureOpen: function() {} };
    if (!sheet || !handle) return noop;

    var state = 'half';          // 'collapsed' | 'half' | 'full'
    var drag  = null;            // { startY, startHeight, moved }

    function headerHeight() { return header ? header.offsetHeight : 0; }

    function snapHeights() {
        var vh = window.innerHeight;
        return {
            collapsed: handle.offsetHeight,
            half:      Math.round(vh * 0.55),
            full:      vh - headerHeight() - 12
        };
    }

    function isActive() { return MOBILE_QUERY.matches; }

    function setHeight(px, animate) {
        sheet.classList.toggle('is-dragging', !animate);
        sheet.style.height = px + 'px';
    }

    function snapTo(next) {
        state = next;
        setHeight(snapHeights()[state], true);
        sheet.dataset.state = state;
        if (grip) grip.setAttribute('aria-expanded', state === 'collapsed' ? 'false' : 'true');
    }

    function nearestState(px) {
        var h = snapHeights();
        return ['collapsed', 'half', 'full'].reduce(function(best, key) {
            return Math.abs(h[key] - px) < Math.abs(h[best] - px) ? key : best;
        }, 'half');
    }

    function apply() {
        document.documentElement.style.setProperty('--results-header-h', headerHeight() + 'px');
        if (isActive()) {
            snapTo(state);
        } else {
            sheet.style.height = '';
            sheet.classList.remove('is-dragging');
            delete sheet.dataset.state;
        }
    }

    handle.addEventListener('pointerdown', function(e) {
        if (!isActive()) return;
        drag = { startY: e.clientY, startHeight: sheet.offsetHeight, moved: false };
        handle.setPointerCapture(e.pointerId);
    });

    handle.addEventListener('pointermove', function(e) {
        if (!drag) return;
        var dy = drag.startY - e.clientY;
        if (Math.abs(dy) > 4) drag.moved = true;
        if (!drag.moved) return;
        var h = snapHeights();
        var next = Math.min(h.full, Math.max(h.collapsed, drag.startHeight + dy));
        setHeight(next, false);
    });

    function endDrag() {
        if (!drag) return;
        var wasDrag = drag.moved;
        drag = null;
        if (wasDrag) {
            snapTo(nearestState(sheet.offsetHeight));
        } else {
            // Tap on the header cycles: collapsed → half → full → half
            snapTo(state === 'collapsed' ? 'half' : state === 'half' ? 'full' : 'half');
        }
    }

    handle.addEventListener('pointerup', endDrag);
    handle.addEventListener('pointercancel', endDrag);

    if (grip) {
        // Keyboard access: Enter/Space on the grip toggles the sheet.
        grip.addEventListener('keydown', function(e) {
            if (e.key === 'Enter' || e.key === ' ') {
                e.preventDefault();
                snapTo(state === 'full' ? 'collapsed' : state === 'half' ? 'full' : 'half');
            }
        });
    }

    window.addEventListener('resize', apply);
    MOBILE_QUERY.addEventListener('change', apply);
    apply();

    return {
        isActive: isActive,
        visibleHeight: function() { return isActive() ? sheet.offsetHeight : 0; },
        /** Make sure cards are visible (e.g. after tapping a map pin). */
        ensureOpen: function() { if (isActive() && state === 'collapsed') snapTo('half'); }
    };
})();
