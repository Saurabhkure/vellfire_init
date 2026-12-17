/**
 * results-map.js
 * Overview map + per-card mini-map using Maps JS API (importLibrary / loading=async).
 * Uses classic google.maps.Marker + SymbolPath — no Map ID required.
 */

/* ── Load Maps JS API ──────────────────────────────────────────────────── */
(function() {
    var key = window.MAPS_API_KEY;
    if (!key) return;
    var s = document.createElement('script');
    s.src = 'https://maps.googleapis.com/maps/api/js?key=' + encodeURIComponent(key) +
            '&loading=async&libraries=geometry,marker&callback=initOverviewMap';
    s.async = true;
    document.head.appendChild(s);
})();

/* ── Shared state ──────────────────────────────────────────────────────── */
var overviewMap = null;
var markers     = [];   // { marker } parallel to station cards
var activeIndex = -1;
var mapsCache   = null;

/* ── Helpers ───────────────────────────────────────────────────────────── */
function getCards() {
    return Array.from(document.querySelectorAll('#stationList .station-card'));
}

function escHtml(str) {
    return String(str).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;');
}

async function loadMaps() {
    if (mapsCache) return mapsCache;
    var mapsLib   = await google.maps.importLibrary('maps');
    var markerLib = await google.maps.importLibrary('marker');
    var geoLib    = await google.maps.importLibrary('geometry');
    var coreLib   = await google.maps.importLibrary('core');
    mapsCache = {
        Map:                   mapsLib.Map,
        Polyline:              mapsLib.Polyline,
        AdvancedMarkerElement: markerLib.AdvancedMarkerElement,
        PinElement:            markerLib.PinElement,
        encoding:              geoLib.encoding,
        spherical:             geoLib.spherical,
        LatLngBounds:          coreLib.LatLngBounds,
        ControlPosition:       coreLib.ControlPosition
    };
    return mapsCache;
}

/* ── 1. Overview map (Maps JS callback) ────────────────────────────────── */
async function initOverviewMap() {
    var mapEl = document.getElementById('overviewMap');
    if (!mapEl) return;

    var cards = getCards();
    if (cards.length === 0) {
        mapEl.style.display = 'none';
        return;
    }

    await new Promise(function(resolve) { requestAnimationFrame(function() { requestAnimationFrame(resolve); }); });

    try {
        var G = await loadMaps();

        var centre;
        if (window.USER_LAT && window.USER_LNG) {
            centre = { lat: parseFloat(window.USER_LAT), lng: parseFloat(window.USER_LNG) };
        } else {
            centre = { lat: parseFloat(cards[0].dataset.lat), lng: parseFloat(cards[0].dataset.lng) };
        }

        // IMPORTANT: do NOT set styles[] when mapId is used — they are mutually exclusive
        var sheetMode = sheetActive();
        // iPhone Safari has no element Fullscreen API, so Google hides its button there —
        // use our own CSS "fill the screen" control instead.
        var nativeFullscreen = !!(document.fullscreenEnabled || document.webkitFullscreenEnabled);
        overviewMap = new G.Map(mapEl, {
            center:             centre,
            zoom:               12,
            mapId:              'DEMO_MAP_ID',
            mapTypeControl:     false,
            streetViewControl:  false,
            fullscreenControl:  nativeFullscreen,
            fullscreenControlOptions: { position: G.ControlPosition.RIGHT_TOP },
            zoomControl:        true,
            zoomControlOptions: { position: G.ControlPosition.RIGHT_CENTER },
            // Page doesn't scroll in bottom-sheet mode, so one-finger pan is safe there.
            gestureHandling:    sheetMode ? 'greedy' : 'cooperative'
        });

        // Keep gesture handling in sync if the layout switches (rotation, resize, DevTools device mode).
        window.matchMedia('(max-width: 767px)').addEventListener('change', function() {
            overviewMap.setOptions({ gestureHandling: sheetActive() ? 'greedy' : 'cooperative' });
        });

        // Initial framing covers only you + the nearest pumps (+ the fastest route), not the whole trip.
        var bounds = new G.LatLngBounds();
        var featured = nearestCardIndexes(cards, FEATURED_PIN_COUNT);

        // Recenter control
        if (window.USER_LAT && window.USER_LNG) {
            var recenterBtn = document.createElement('button');
            recenterBtn.type = 'button';
            recenterBtn.className = 'map-recenter-btn';
            recenterBtn.title = 'Back to your location';
            recenterBtn.setAttribute('aria-label', 'Back to your location');
            recenterBtn.innerHTML =
                '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">' +
                '<circle cx="12" cy="12" r="7"/><circle cx="12" cy="12" r="2.5" fill="currentColor"/>' +
                '<path d="M12 2v3M12 19v3M2 12h3M19 12h3"/></svg>';
            recenterBtn.addEventListener('click', function() {
                overviewMap.panTo(centre);
                overviewMap.setZoom(15);
            });
            overviewMap.controls[G.ControlPosition.RIGHT_CENTER].push(recenterBtn);
        }

        if (!nativeFullscreen) addExpandControl(G, mapEl);

        // Full trip route (route mode) — Google Maps style: darker blue casing under a bright blue line
        var tripPath = null;
        if (window.ROUTE_POLYLINE) {
            try {
                tripPath = G.encoding.decodePath(window.ROUTE_POLYLINE);
                new G.Polyline({
                    path: tripPath, map: overviewMap, clickable: false,
                    strokeColor: ROUTE_CASING_COLOR, strokeWeight: 9, strokeOpacity: 1, zIndex: 1
                });
                new G.Polyline({
                    path: tripPath, map: overviewMap, clickable: false,
                    strokeColor: ROUTE_COLOR, strokeWeight: 6, strokeOpacity: 1, zIndex: 2
                });
            } catch (pe) { console.warn('Polyline draw failed:', pe.message); }
        }

        var fastestCard = drawFastestRoute(G, cards, tripPath, bounds);

        // Source / user marker — car with pulsing halo
        if (window.USER_LAT && window.USER_LNG) {
            var carEl = document.createElement('div');
            carEl.className = 'map-you';
            carEl.innerHTML =
                '<div class="map-you-halo"></div>' +
                '<div class="map-you-car">' +
                '<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24" fill="#ffffff" aria-hidden="true">' +
                '<path d="M18.92 6.01C18.72 5.42 18.16 5 17.5 5h-11c-.66 0-1.21.42-1.42 1.01L3 12v8c0 .55.45 1 1 1h1c.55 0 1-.45 1-1v-1h12v1c0 .55.45 1 1 1h1c.55 0 1-.45 1-1v-8l-2.08-5.99zM6.5 16c-.83 0-1.5-.67-1.5-1.5S5.67 13 6.5 13s1.5.67 1.5 1.5S7.33 16 6.5 16zm11 0c-.83 0-1.5-.67-1.5-1.5s.67-1.5 1.5-1.5 1.5.67 1.5 1.5-.67 1.5-1.5 1.5zM5 11l1.5-4.5h11L19 11H5z"/>' +
                '</svg></div>' +
                '<div class="map-you-label">You are here</div>';
            new G.AdvancedMarkerElement({
                map: overviewMap, position: centre, content: carEl, title: 'Your location',
                zIndex: 999
            });
            bounds.extend(centre);
        }

        // Destination marker (outside the initial framing — visible when panning/zooming out)
        if (window.DEST_LAT && window.DEST_LNG) {
            var destPos = { lat: parseFloat(window.DEST_LAT), lng: parseFloat(window.DEST_LNG) };
            // Google Maps style destination: red pin with a dark-red dot
            var destPin = new G.PinElement({
                background: '#EA4335', borderColor: '#B31412', glyphColor: '#B31412', scale: 1.15
            });
            new G.AdvancedMarkerElement({
                map: overviewMap, position: destPos, content: destPin.element, title: 'Destination'
            });
        }

        // Shared InfoWindow — one instance reused across all markers
        var infoWindow = new (await google.maps.importLibrary('maps')).InfoWindow();

        // Station markers
        cards.forEach(function(card, i) {
            var lat = parseFloat(card.dataset.lat);
            var lng = parseFloat(card.dataset.lng);
            if (isNaN(lat) || isNaN(lng)) return;

            var pos    = { lat: lat, lng: lng };
            var nameEl = card.querySelector('.card-station-name');
            var name   = nameEl ? nameEl.textContent.trim() : ('Station ' + (i + 1));

            var distEl     = card.querySelector('.info-block .info-value:not(.info-na)');
            var durEl      = card.querySelector('.info-block .info-sub');

            // ── Pin: brand marker + number badge + "Name • 1.4 km (5 min)" chip ──
            // Only the nearest pumps (and the fastest one) show their chip by default;
            // others reveal it when selected.
            var isFastest  = card === fastestCard;
            var isFeatured = featured.indexOf(i) >= 0 || isFastest;
            var pinWrap = document.createElement('div');
            pinWrap.className = 'map-pin' + (isFeatured ? '' : ' map-pin--compact') + (isFastest ? ' map-pin--fastest' : '');

            var badgeEl  = card.querySelector('.brand-badge');
            var markerEl = document.createElement('div');
            markerEl.className = 'map-pin-marker ' + (badgeEl ? badgeEl.className : 'brand-badge brand-badge--unknown');
            // Brand logo when the card has one, otherwise the card's initials text.
            var logoEl  = badgeEl ? badgeEl.querySelector('img.brand-logo') : null;
            var brandEl;
            if (logoEl) {
                brandEl = document.createElement('img');
                brandEl.className = 'map-pin-brand map-pin-logo';
                brandEl.src = logoEl.src;
                brandEl.alt = '';
            } else {
                brandEl = document.createElement('span');
                brandEl.className = 'map-pin-brand';
                brandEl.textContent = badgeEl ? badgeEl.textContent.trim() : '';
            }
            var labelEl = document.createElement('span');
            labelEl.className = 'map-pin-num';
            labelEl.textContent = String(i + 1);
            markerEl.appendChild(brandEl);
            markerEl.appendChild(labelEl);

            var chipEl = document.createElement('div');
            chipEl.className = 'map-pin-chip';
            chipEl.innerHTML = (isFastest ? '<span class="map-pin-fastest" title="Fastest">⚡</span>' : '') +
                '<strong>' + escHtml(shortName(name)) + '</strong>' +
                (distEl ? ' • ' + escHtml(distEl.textContent.trim()) +
                          (durEl ? ' (' + escHtml(durEl.textContent.trim()) + ')' : '') : '');
            pinWrap.appendChild(markerEl);
            pinWrap.appendChild(chipEl);

            var stationMarker = new G.AdvancedMarkerElement({
                map: overviewMap, position: pos, content: pinWrap, title: name
            });

            // ── Build popup content ──
            var open       = card.dataset.open;
            var rating     = parseFloat(card.dataset.rating) || 0;
            var ratingCntEl = card.querySelector('.rating-count');

            var openBadge = open === '1'
                ? '<span style="color:#22c55e;font-weight:600;">● Open now</span>'
                : open === '0' ? '<span style="color:#ef4444;font-weight:600;">● Closed</span>' : '';

            var ratingBadge = rating > 0
                ? '<span style="color:#f59e0b;">★ ' + rating.toFixed(1) + '</span>' +
                  (ratingCntEl ? ' <span style="color:#9aabb8;font-size:.75rem;">' + ratingCntEl.textContent.trim() + '</span>' : '')
                : '';

            var driveText = distEl
                ? (distEl.textContent.trim() + (durEl ? ' &nbsp;·&nbsp; ' + durEl.textContent.trim() : ''))
                : '';

            // Google's restroom flag; nothing is shown when it's unknown.
            var washroomText = card.dataset.washroom === 'AVAILABLE'   ? 'Washroom available'
                             : card.dataset.washroom === 'UNAVAILABLE' ? 'No washroom' : '';
            var washroomColor = card.dataset.washroom === 'AVAILABLE' ? '#22c55e' : '#9aabb8';

            // Reuse the card's server-built link (documented Maps URLs format — works in the iOS/Android apps).
            var mapsBtn = card.querySelector('.btn-maps');
            var mapsUrl = mapsBtn ? mapsBtn.href :
                'https://www.google.com/maps/search/?api=1&query=' + encodeURIComponent(lat + ',' + lng) +
                '&query_place_id=' + encodeURIComponent(card.dataset.placeId);

            var popupContent = document.createElement('div');
            popupContent.style.cssText = 'font-family:Inter,sans-serif;min-width:200px;max-width:260px;line-height:1.5;';
            popupContent.innerHTML =
                '<div style="font-size:.95rem;font-weight:700;color:#1a2e3b;margin-bottom:.35rem;">' + escHtml(name) + '</div>' +
                '<div style="font-size:.8rem;display:flex;gap:.6rem;flex-wrap:wrap;margin-bottom:.4rem;">' +
                    openBadge + (openBadge && ratingBadge ? '<span style="color:#d1d5db;">|</span>' : '') + ratingBadge +
                '</div>' +
                (driveText ? '<div style="font-size:.8rem;color:#5a6e7f;margin-bottom:.3rem;">🚗 ' + driveText + '</div>' : '') +
                (washroomText ? '<div style="font-size:.8rem;color:' + washroomColor + ';margin-bottom:.5rem;">🚻 ' + escHtml(washroomText) + '</div>' : '') +
                '<a href="' + escHtml(mapsUrl) + '" target="_blank" rel="noopener" ' +
                'style="font-size:.78rem;font-weight:600;color:#1d7b6e;text-decoration:none;">↗ Open in Google Maps</a>';

            stationMarker.addListener('click', (function(idx, c, content) {
                return function() {
                    infoWindow.setContent(content);
                    infoWindow.open({ map: overviewMap, anchor: stationMarker });
                    highlightCard(idx);
                    if (window.revealStationCard) window.revealStationCard(c);   // card may be behind "Show more"
                    if (window.resultsSheet) window.resultsSheet.ensureOpen();
                    c.scrollIntoView({ behavior: 'smooth', block: sheetActive() ? 'start' : 'center' });
                };
            })(i, card, popupContent));

            card.addEventListener('click', (function(idx) {
                return function() { highlightCard(idx); };
            })(i));

            // markers[] is indexed by data-index (server order), not by current DOM order.
            markers[parseInt(card.dataset.index, 10)] = { marker: stationMarker, labelEl: labelEl, pinEl: pinWrap };
            if (isFeatured) bounds.extend(pos);
        });

        if (!bounds.isEmpty()) {
            var ne = bounds.getNorthEast(), sw = bounds.getSouthWest();
            if (ne.equals(sw)) {
                // Single point — fitBounds would zoom in to the maximum.
                overviewMap.setCenter(ne);
                overviewMap.setZoom(15);
            } else {
                overviewMap.fitBounds(bounds, {
                    top: 64, left: 40,
                    right: Math.round(Math.min(200, mapEl.clientWidth * 0.35)),   // room for the name chips
                    bottom: (window.resultsSheet ? window.resultsSheet.visibleHeight() : 0) + 24
                });
            }
        }

    } catch (err) {
        console.error('Overview map error:', err);
        mapEl.style.height = 'auto';
        mapEl.innerHTML =
            '<p style="padding:1rem;text-align:center;color:#c0392b;font-size:.85rem;font-weight:500;">' +
            'Map error: ' + (err.message || 'unknown') + '</p>';
    }
}

/* ── 2. Highlight helpers ──────────────────────────────────────────────── */
function cardByIndex(index) {
    return document.querySelector('#stationList .station-card[data-index="' + index + '"]');
}

function highlightCard(index) {
    if (activeIndex === index) return;

    if (activeIndex >= 0) {
        var prev = cardByIndex(activeIndex);
        prev && prev.classList.remove('card-highlighted');
        setMarkerHighlight(activeIndex, false);
    }
    var next = cardByIndex(index);
    next && next.classList.add('card-highlighted');
    setMarkerHighlight(index, true);

    if (overviewMap && markers[index]) {
        overviewMap.panTo(markers[index].marker.position);
    }
    activeIndex = index;
}

function setMarkerHighlight(index, active) {
    if (!markers[index]) return;
    markers[index].pinEl.classList.toggle('is-active', active);
    markers[index].marker.zIndex = active ? 500 : null;
}

/* ── 3. Helpers for the redesigned map ─────────────────────────────────── */
var EXPAND_ICON =
    '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">' +
    '<path d="M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"/></svg>';
var COLLAPSE_ICON =
    '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">' +
    '<path d="M9 4v5H4M15 4v5h5M9 20v-5H4M15 20v-5h5"/></svg>';

/** Fullscreen stand-in for browsers without the Fullscreen API (iPhone Safari). */
function addExpandControl(G, mapEl) {
    var pane = mapEl.closest('.map-pane');
    if (!pane) return;

    var btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'map-recenter-btn map-expand-btn';

    function setExpanded(on) {
        pane.classList.toggle('map-pane--expanded', on);
        document.documentElement.classList.toggle('map-expanded', on);
        var label = on ? 'Exit full screen map' : 'Full screen map';
        btn.title = label;
        btn.setAttribute('aria-label', label);
        btn.setAttribute('aria-pressed', on ? 'true' : 'false');
        btn.innerHTML = on ? COLLAPSE_ICON : EXPAND_ICON;
    }

    btn.addEventListener('click', function() {
        setExpanded(!pane.classList.contains('map-pane--expanded'));
    });
    document.addEventListener('keydown', function(e) {
        if (e.key === 'Escape' && pane.classList.contains('map-pane--expanded')) setExpanded(false);
    });

    setExpanded(false);
    overviewMap.controls[G.ControlPosition.RIGHT_TOP].push(btn);
}

function sheetActive() {
    return !!(window.resultsSheet && window.resultsSheet.isActive());
}

/** Keeps map chips compact: "IndianOil - Singh Fuel Station" → "Singh Fuel Station". */
function shortName(name) {
    var parts = String(name).split(/\s+[-–|]\s+/);
    var base  = parts.length > 1 ? parts[parts.length - 1] : parts[0];
    return base.length > 20 ? base.slice(0, 19) + '…' : base;
}

var FEATURED_PIN_COUNT = 3;
var NO_VALUE = 999999999;   // sentinel used by the template for missing distance/duration

/** Indexes (server order) of the `count` closest stations by driving distance. */
function nearestCardIndexes(cards, count) {
    return cards
        .map(function(card, i) { return { i: i, d: parseInt(card.dataset.distance, 10) }; })
        .sort(function(a, b) { return (isNaN(a.d) ? NO_VALUE : a.d) - (isNaN(b.d) ? NO_VALUE : b.d); })
        .slice(0, count)
        .map(function(x) { return x.i; });
}

/**
 * Trip route cut from the start to the point nearest the station, then on to the station.
 * Route mode has no per-station path, so this approximates "the way to the pump".
 */
function tripPathUpTo(G, tripPath, lat, lng) {
    var target = new google.maps.LatLng(lat, lng);
    var bestIdx = 0, bestDist = Infinity;
    tripPath.forEach(function(pt, idx) {
        var d = G.spherical.computeDistanceBetween(pt, target);
        if (d < bestDist) { bestDist = d; bestIdx = idx; }
    });
    return tripPath.slice(0, bestIdx + 1).concat([target]);
}

var ROUTE_COLOR        = '#1A73E8';   // Google Maps route blue
var ROUTE_CASING_COLOR = '#1557B0';

/**
 * Finds the station with the shortest drive time, shows the "Fastest Route" badge and
 * returns its card (or null).
 * Nearby mode draws a teal line along that station's own polyline. Route mode draws no
 * extra line — the blue trip route is already on the map — and only uses the trip route
 * up to the pump for the initial map framing.
 */
function drawFastestRoute(G, cards, tripPath, bounds) {
    var fastest = null;
    cards.forEach(function(card) {
        var dur = parseInt(card.dataset.duration, 10);
        if (isNaN(dur) || dur >= NO_VALUE) return;
        if (!tripPath && !card.dataset.polyline) return;
        if (!fastest || dur < parseInt(fastest.dataset.duration, 10)) fastest = card;
    });
    if (!fastest) return null;

    try {
        if (tripPath) {
            tripPathUpTo(G, tripPath, parseFloat(fastest.dataset.lat), parseFloat(fastest.dataset.lng))
                .forEach(function(pt) { bounds.extend(pt); });
        } else {
            var path = G.encoding.decodePath(fastest.dataset.polyline);
            new G.Polyline({
                path: path, map: overviewMap,
                strokeColor: '#1d7b6e', strokeWeight: 6, strokeOpacity: 0.95, zIndex: 10
            });
            path.forEach(function(pt) { bounds.extend(pt); });
        }
    } catch (pe) {
        console.warn('Fastest route draw failed:', pe.message);
        return null;
    }

    var badge  = document.getElementById('fastestBadge');
    var text   = document.getElementById('fastestBadgeText');
    var distEl = fastest.querySelector('.info-block .info-value:not(.info-na)');
    if (badge && text) {
        text.textContent = 'Fastest Route' + (distEl ? ' • ' + distEl.textContent.trim() : '');
        badge.hidden = false;
    }
    return fastest;
}

/* ── Auth failure ──────────────────────────────────────────────────────── */
window.gm_authFailure = function() {
    var mapEl = document.getElementById('overviewMap');
    if (mapEl) {
        mapEl.style.height = 'auto';
        mapEl.innerHTML =
            '<p style="padding:1rem;text-align:center;color:#c0392b;font-size:.85rem;font-weight:500;">' +
            'Maps JavaScript API is not enabled for this key.</p>';
    }
};
