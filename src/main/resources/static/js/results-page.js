/**
 * results-page.js
 * Results screen: sorting, header locality, and the draggable bottom sheet (mobile).
 */

/* ── Sorting, filtering and "Show more" paging ─────────────────────────────
   Cards stay in the DOM; visibility is driven by two classes:
     is-filtered-out — hidden by the "Currently Open" filter or the EV / CNG switches
     is-paged-out    — beyond the number of cards revealed so far
   ──────────────────────────────────────────────────────────────────────── */
var stationListEl = document.getElementById('stationList');
var PAGE_SIZE     = stationListEl ? (parseInt(stationListEl.dataset.pageSize, 10) || 10) : 10;
var shownLimit    = PAGE_SIZE;
var openOnly      = false;
var fuelFilters   = { ev: false, cng: false };

function stationCards() {
    return stationListEl ? Array.from(stationListEl.querySelectorAll('.station-card')) : [];
}

/** Applies filter + paging to the cards in their current DOM order and updates the counters. */
function applyPaging() {
    var matching = 0;
    stationCards().forEach(function(card) {
        // Fuel switches combine with OR: with both on, a pump offering either EV or CNG stays.
        var anyFuel   = fuelFilters.ev || fuelFilters.cng;
        var fuelMatch = !anyFuel
            || (fuelFilters.ev  && card.dataset.ev  === '1')
            || (fuelFilters.cng && card.dataset.cng === '1');
        var matches = (!openOnly || card.dataset.open === '1') && fuelMatch;
        card.classList.toggle('is-filtered-out', !matches);
        if (matches) matching++;
        card.classList.toggle('is-paged-out', matches && matching > shownLimit);
    });

    var countEl = document.getElementById('visibleCount');
    if (countEl) countEl.textContent = matching;
    updateFilterEmpty(matching);

    var wrap = document.getElementById('showMoreWrap');
    if (!wrap) return;
    var shown     = Math.min(shownLimit, matching);
    var remaining = matching - shown;
    // The area stays visible while there's anything to expand or collapse.
    wrap.hidden = matching <= PAGE_SIZE;
    document.getElementById('showMoreStatus').textContent = 'Showing ' + shown + ' of ' + matching + ' pumps';
    document.getElementById('showMoreLabel').textContent  = 'Show ' + Math.min(PAGE_SIZE, remaining) + ' more';
    document.getElementById('showMoreBtn').hidden = remaining <= 0;
    var lessBtn = document.getElementById('showLessBtn');
    if (lessBtn) lessBtn.hidden = shown <= PAGE_SIZE;
}

/** Explains an empty list when the EV / CNG switches filter out every pump. */
function updateFilterEmpty(matching) {
    var box = document.getElementById('filterEmpty');
    if (!box) return;
    var fuels = [];
    if (fuelFilters.ev)  fuels.push('EV charging');
    if (fuelFilters.cng) fuels.push('CNG');
    box.hidden = matching > 0 || fuels.length === 0;
    if (box.hidden) return;
    document.getElementById('filterEmptyTitle').textContent =
        'No pumps with ' + fuels.join(' or ') + (openOnly ? ' are open right now' : ' found here');
}

function sortStations(mode) {
    if (!stationListEl) return;
    openOnly = mode === 'open';
    if (!openOnly) {
        var cards = stationCards();
        cards.sort(function(a, b) {
            if (mode === 'nearest') return parseInt(a.dataset.distance) - parseInt(b.dataset.distance);
            if (mode === 'fastest') return parseInt(a.dataset.duration)  - parseInt(b.dataset.duration);
            if (mode === 'rating')  return parseFloat(b.dataset.rating)  - parseFloat(a.dataset.rating);
            return 0;
        });
        cards.forEach(function(card) { stationListEl.appendChild(card); });
    }
    shownLimit = PAGE_SIZE;   // a new order/filter starts from the first page again
    applyPaging();
}

/** Reveals enough pages that {@code card} is visible (used when its map pin is tapped). */
window.revealStationCard = function(card) {
    if (!card || !card.classList.contains('is-paged-out')) return;
    var position = stationCards().filter(function(c) { return !c.classList.contains('is-filtered-out'); }).indexOf(card);
    if (position < 0) return;
    shownLimit = Math.ceil((position + 1) / PAGE_SIZE) * PAGE_SIZE;
    applyPaging();
};

var sortSelectEl = document.getElementById('sortSelect');
if (sortSelectEl) {
    sortSelectEl.addEventListener('change', function() { sortStations(sortSelectEl.value); });
}

document.querySelectorAll('.fuel-toggle').forEach(function(toggle) {
    toggle.addEventListener('click', function() {
        var key = toggle.dataset.filter;
        fuelFilters[key] = !fuelFilters[key];
        toggle.setAttribute('aria-checked', fuelFilters[key] ? 'true' : 'false');
        shownLimit = PAGE_SIZE;   // a new filter starts from the first page again
        applyPaging();
    });
});

var showMoreBtn = document.getElementById('showMoreBtn');
if (showMoreBtn) {
    showMoreBtn.addEventListener('click', function() {
        var visibleBefore = visibleCards().length;
        shownLimit += PAGE_SIZE;
        applyPaging();

        // Take the user to the first card that just opened (not the button at the bottom).
        var firstNew = visibleCards()[visibleBefore];
        if (firstNew) {
            firstNew.scrollIntoView({ behavior: 'smooth', block: 'start' });
            // Keyboard/screen-reader users continue from the new card; preventScroll keeps the
            // smooth scroll above from being overridden by a jump to the focused element.
            firstNew.setAttribute('tabindex', '-1');
            firstNew.focus({ preventScroll: true });
        }
    });
}

function visibleCards() {
    return stationCards().filter(function(c) {
        return !c.classList.contains('is-filtered-out') && !c.classList.contains('is-paged-out');
    });
}

var showLessBtn = document.getElementById('showLessBtn');
if (showLessBtn) {
    showLessBtn.addEventListener('click', function() {
        shownLimit = PAGE_SIZE;
        applyPaging();
        // The list just got much shorter: bring the buttons (now right after card 10) back into view.
        document.getElementById('showMoreWrap').scrollIntoView({ behavior: 'smooth', block: 'nearest' });
        showMoreBtn.focus({ preventScroll: true });
    });
}

applyPaging();

/* ── Amenities: "+N more" expands the list in place, "Show less" collapses it ── */
if (stationListEl) {
    stationListEl.addEventListener('click', function(e) {
        var btn = e.target.closest('.amenity-toggle');
        if (!btn) return;
        e.stopPropagation();   // don't also select the card / pan the map
        var rest = btn.parentNode.querySelector('.amenity-rest');
        if (!rest) return;
        var expand = rest.hidden;
        rest.hidden = !expand;
        btn.setAttribute('aria-expanded', expand ? 'true' : 'false');
        btn.textContent = expand ? 'Show less' : btn.dataset.moreLabel;
    }, true);   // capture phase: runs before the card's own click handler (results-map.js), so stopPropagation keeps it from firing
}

/* ── Fuel type row: ‹ › scroll buttons ─────────────────────────────────────
   Each card's fuel chips scroll sideways. A button shows only when there's
   more to see in its direction. A ResizeObserver re-checks when a card's
   width changes — including when "Show more" reveals a card that was hidden
   (hidden cards measure 0 wide, so they can't be checked up front). */
(function() {
    var scrollers = document.querySelectorAll('.fuel-scroller');
    if (!scrollers.length) return;

    function update(row, prev, next) {
        var maxScroll = row.scrollWidth - row.clientWidth;
        prev.hidden = row.scrollLeft <= 2;
        next.hidden = maxScroll <= 2 || row.scrollLeft >= maxScroll - 2;
    }

    var observer = 'ResizeObserver' in window ? new ResizeObserver(function(entries) {
        entries.forEach(function(entry) { entry.target.__fuelUpdate && entry.target.__fuelUpdate(); });
    }) : null;

    scrollers.forEach(function(scroller) {
        var row  = scroller.querySelector('.fuel-chips');
        var prev = scroller.querySelector('.fuel-scroll-btn--prev');
        var next = scroller.querySelector('.fuel-scroll-btn--next');
        if (!row || !prev || !next) return;

        var refresh = function() { update(row, prev, next); };
        row.__fuelUpdate = refresh;

        // Move by most of the visible width so the next chips slide fully into view.
        var step = function(direction) {
            row.scrollBy({ left: direction * Math.max(80, row.clientWidth * 0.7), behavior: 'smooth' });
        };
        next.addEventListener('click', function(e) { e.stopPropagation(); step(1); });
        prev.addEventListener('click', function(e) { e.stopPropagation(); step(-1); });
        row.addEventListener('scroll', refresh, { passive: true });

        if (observer) observer.observe(row);
        refresh();
    });

    if (!observer) {
        window.addEventListener('resize', function() {
            scrollers.forEach(function(s) { var r = s.querySelector('.fuel-chips'); r && r.__fuelUpdate && r.__fuelUpdate(); });
        });
    }
})();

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
        if (e.target.closest('.fuel-filter-bar')) return;   // let the EV / CNG switches take the tap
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

    /* ── Scroll-linked sheet (Google Maps style) ──────────────────────────
       Half:  the user scrolls the cards up        → expand to full screen.
       Full:  the user scrolls back to the 1st card,
              or pulls down while already there    → back to half (map visible).
       Only *user* scrolling counts (touch / wheel / keyboard). Scrolls made by
       the app — a map pin scrolling to its card, "Show more" scrolling to the
       new cards — must not move the sheet, or tapping a pin would hide the map. */
    var scrollEl       = document.getElementById('sheetScroll');
    var EXPAND_AFTER   = 8;     // px of list scroll in half state before expanding
    var PULL_TO_HALF   = 40;    // px pulled down at the top (touch) before collapsing
    var WHEEL_TO_HALF  = 60;    // accumulated upward wheel delta at the top before collapsing
    var INTENT_MS      = 900;   // a scroll this soon after user input counts as the user's

    if (scrollEl) {
        var lastIntent   = 0;
        var lastTop      = 0;
        var touchStartY  = null;
        var touchAtTop   = false;
        var wheelSum     = 0;
        var wheelAtTop   = false;
        var lastWheelAt  = 0;

        var userIsScrolling = function() { return Date.now() - lastIntent < INTENT_MS; };
        var markIntent      = function() { lastIntent = Date.now(); };

        scrollEl.addEventListener('keydown', markIntent);

        scrollEl.addEventListener('scroll', function() {
            var top = scrollEl.scrollTop;
            if (isActive() && userIsScrolling()) {
                if (state === 'half' && top > EXPAND_AFTER) {
                    snapTo('full');
                } else if (state === 'full' && top <= 0 && lastTop > 0) {
                    snapTo('half');                       // scrolled back up to the first card
                }
            }
            lastTop = top;
        }, { passive: true });

        // Touch: pulling down while the list is already at its top collapses to half.
        scrollEl.addEventListener('touchstart', function(e) {
            markIntent();
            touchStartY = e.touches[0].clientY;
            touchAtTop  = scrollEl.scrollTop <= 0;
        }, { passive: true });

        scrollEl.addEventListener('touchmove', function(e) {
            markIntent();
            if (touchStartY === null || !isActive() || state !== 'full' || !touchAtTop) return;
            if (scrollEl.scrollTop <= 0 && e.touches[0].clientY - touchStartY > PULL_TO_HALF) {
                touchStartY = null;
                snapTo('half');
            }
        }, { passive: true });

        scrollEl.addEventListener('touchend', function() { touchStartY = null; }, { passive: true });

        // Mouse wheel / trackpad (e.g. DevTools device mode): same rule as the touch pull.
        scrollEl.addEventListener('wheel', function(e) {
            markIntent();
            var now = Date.now();
            if (now - lastWheelAt > 250) {               // a new wheel gesture
                wheelSum   = 0;
                wheelAtTop = scrollEl.scrollTop <= 0;    // only a gesture that *starts* at the top can collapse
            }
            lastWheelAt = now;
            if (!isActive() || state !== 'full' || !wheelAtTop || scrollEl.scrollTop > 0) return;
            wheelSum += e.deltaY;
            if (wheelSum < -WHEEL_TO_HALF) {
                wheelSum = 0;
                snapTo('half');
            }
        }, { passive: true });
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
