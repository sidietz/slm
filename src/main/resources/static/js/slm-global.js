(function () {
    'use strict';
    if (window.__SLM_GLOBAL_INIT) return;
    window.__SLM_GLOBAL_INIT = true;

    const STATIC_COMMANDS = [
        { title: 'Home Dashboard', subtitle: 'Today at a Glance & Module Hub', url: '/', icon: 'bi-house-door', badge: 'Page' },
        { title: 'Sessions Hub', subtitle: 'Unified Time Tracking & Four Pillars', url: '/sessions', icon: 'bi-stopwatch', badge: 'Page' },
        { title: 'Calendar & Tasks', subtitle: 'Nextcloud CalDAV Events, Overlays & VTODO Tasks', url: '/calendar', icon: 'bi-calendar3', badge: 'Page' },
        { title: 'Life Insights & Analytics', subtitle: 'Weekly/Monthly Review, Habit Heatmap & Correlations', url: '/insights', icon: 'bi-graph-up-arrow', badge: 'Page' },
        { title: 'AI Chat Assistant', subtitle: 'Natural-language SLM assistant with MCP tools', url: '/chat', icon: 'bi-chat-dots', badge: 'Page' },
        { title: 'University Courses', subtitle: 'Semesters, Lectures, Notes & Exams', url: '/courses', icon: 'bi-mortarboard', badge: 'Page' },
        { title: 'Learning Plans (Lernpläne)', subtitle: 'Exam Study Checklists & Async AI Generation', url: '/learning-plans', icon: 'bi-card-checklist', badge: 'Page' },
        { title: 'Finance Management', subtitle: 'Accounting, Salary, Tax, Purchases & Contracts', url: '/finance-management', icon: 'bi-wallet2', badge: 'Page' },
        { title: 'Double-Entry Accounting', subtitle: 'Ledger, Accounts, Templates, Budgets & Reports', url: '/accounting', icon: 'bi-journal-bookmark', badge: 'Page' },
        { title: 'Receipt & Invoice OCR', subtitle: 'Scan Receipt Photos/PDFs & Auto-Book into Accounting', url: '/accounting/receipts', icon: 'bi-receipt-cutoff', badge: 'Page' },
        { title: 'Personal Document Vault', subtitle: 'Archive PDFs, Warranties, Policies & Expiry Alerts', url: '/documents', icon: 'bi-folder2-open', badge: 'Page' },
        { title: 'Health, Labs & Drug Levels', subtitle: 'Lab/TDM PDF-OCR, Medications, Biometrics, Impfpass & Workouts', url: '/health', icon: 'bi-heart-pulse-fill', badge: 'Page' },
        { title: 'Background Jobs Monitor', subtitle: 'Unified FIFO Queue for AI Learning Plans & Document OCR', url: '/jobs', icon: 'bi-cpu', badge: 'Page' },
        { title: 'Salary & Earnings', subtitle: 'Payroll & Freelance Compensation Summary', url: '/salary', icon: 'bi-cash-stack', badge: 'Page' },
        { title: 'German Payroll & Tax Calculator', subtitle: 'Brutto-Netto, Working Contracts & Payslip Booking', url: '/tax', icon: 'bi-calculator', badge: 'Page' },
        { title: 'Annual Tax Declaration', subtitle: 'EStG Anlagen Calculator & Tax Items', url: '/tax-declaration', icon: 'bi-file-earmark-spreadsheet', badge: 'Page' },
        { title: 'Tax-Relevant Items & Receipts', subtitle: 'Year-wise Categorized Expenses & Income PDFs', url: '/tax-items', icon: 'bi-receipt-cutoff', badge: 'Page' },
        { title: 'Working Contracts', subtitle: 'Employment Contracts, Salary & Insurance Periods', url: '/working-contracts', icon: 'bi-briefcase', badge: 'Page' },
        { title: 'Purchases (Large Expenses)', subtitle: 'Threshold-filtered Accounting Expenses', url: '/purchases', icon: 'bi-bag-check', badge: 'Page' },
        { title: 'Contracts & Subscriptions', subtitle: 'Recurring Agreements & Split Templates', url: '/contracts', icon: 'bi-file-earmark-check', badge: 'Page' },
        { title: 'People & Contacts (Humans)', subtitle: 'Contacts, Birthdays, Gifts & Dates', url: '/humans', icon: 'bi-people', badge: 'Page' },
        { title: 'Human Events & Milestones', subtitle: 'Birthdays, Anniversaries & Reminders', url: '/human-events', icon: 'bi-balloon', badge: 'Page' },
        { title: 'Gifts', subtitle: 'Given & Received Gifts linked to Accounting', url: '/gifts', icon: 'bi-gift', badge: 'Page' },
        { title: 'Habits & Streaks', subtitle: 'Daily Habit Tracker & Completion Log', url: '/habits', icon: 'bi-check2-circle', badge: 'Page' },
        { title: 'Mood & Journal', subtitle: 'Happiness, Impetus, Stress & Diary', url: '/moods', icon: 'bi-emoji-smile', badge: 'Page' },
        { title: 'Sleep Analytics Chart', subtitle: 'SleepSession Duration & Quality Trends', url: '/sleep-chart', icon: 'bi-moon-stars', badge: 'Page' },
        { title: 'Medical Appointments & Doctors', subtitle: 'Appointments, Doctors & Specialities', url: '/appointments', icon: 'bi-heart-pulse', badge: 'Page' },
        { title: 'Books & Reading', subtitle: 'Library, Authors & Reading Sessions', url: '/books', icon: 'bi-book', badge: 'Page' },
        { title: 'Vehicles & Refuelings', subtitle: 'Cars, Fuel Logs, Car Expenses & TCO', url: '/cars', icon: 'bi-car-front', badge: 'Page' },
        { title: 'Refuelings', subtitle: 'Fuel Economy & Accounting Integration', url: '/refuelings', icon: 'bi-fuel-pump', badge: 'Page' },
        { title: 'Car Expenses & TCO', subtitle: 'Operating Costs & Multi-Vehicle Comparison', url: '/car-expenses', icon: 'bi-wrench-adjustable', badge: 'Page' },
        { title: 'Train Trips & Transit', subtitle: 'Train Lines, Stations & Journeys', url: '/train-trips', icon: 'bi-train-front', badge: 'Page' },
        { title: 'Drones & Flights', subtitle: 'Fleet & Flight Logs', url: '/drones', icon: 'bi-airplane', badge: 'Page' },
        { title: 'Start Coding Timer', subtitle: 'Quick-start live Coding session stopwatch', action: () => openQuickStartWithType('CODING'), icon: 'bi-play-circle-fill', badge: 'Action' },
        { title: 'Start Working Timer', subtitle: 'Quick-start live Working session stopwatch', action: () => openQuickStartWithType('WORKING'), icon: 'bi-play-circle-fill', badge: 'Action' },
        { title: 'Start Study / Lecture Timer', subtitle: 'Quick-start live Course study stopwatch', action: () => openQuickStartWithType('LECTURE'), icon: 'bi-play-circle-fill', badge: 'Action' },
        { title: 'Start Meditation Timer', subtitle: 'Quick-start live Meditation stopwatch', action: () => openQuickStartWithType('MEDITATION'), icon: 'bi-play-circle-fill', badge: 'Action' }
    ];

    function esc(s) {
        return String(s ?? '')
            .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }

    function getCsrfHeaders() {
        const headers = { 'Content-Type': 'application/json' };
        const metaToken = document.querySelector('meta[name="_csrf"]')?.content
            || document.getElementById('slmGlobalCsrf')?.dataset?.token;
        const metaHeader = document.querySelector('meta[name="_csrf_header"]')?.content
            || document.getElementById('slmGlobalCsrf')?.dataset?.header
            || 'X-CSRF-TOKEN';
        if (metaToken) {
            headers[metaHeader] = metaToken;
        }
        return headers;
    }

    function fmtHms(totalSec) {
        const s = Math.max(0, Math.floor(totalSec));
        const h = Math.floor(s / 3600);
        const m = Math.floor((s % 3600) / 60);
        const r = s % 60;
        const pad = (n) => String(n).padStart(2, '0');
        return h > 0 ? `${pad(h)}:${pad(m)}:${pad(r)}` : `${pad(m)}:${pad(r)}`;
    }

    /* =========================================================================
       E2: GLOBAL COMMAND PALETTE (Ctrl+K / Cmd+K)
       ========================================================================= */
    let cmdkBackdrop = null;
    let cmdkInput = null;
    let cmdkResults = null;
    let cmdkFlatItems = [];
    let cmdkSelectedIndex = 0;
    let cmdkDebounceTimer = null;

    function ensureCommandPaletteDom() {
        if (cmdkBackdrop) return;
        cmdkBackdrop = document.createElement('div');
        cmdkBackdrop.id = 'slmCmdkBackdrop';
        cmdkBackdrop.className = 'slm-cmdk-backdrop d-none';
        cmdkBackdrop.innerHTML = `
            <div class="slm-cmdk-dialog" role="dialog" aria-modal="true" aria-label="Command Palette">
                <div class="slm-cmdk-header">
                    <i class="bi bi-search text-muted"></i>
                    <input type="text" id="slmCmdkInput" class="slm-cmdk-input"
                           placeholder="Jump to a page, run an action, or search SLM (humans, courses, notes, ledger, tasks)..."
                           autocomplete="off" />
                    <kbd class="slm-kbd">ESC</kbd>
                </div>
                <div id="slmCmdkResults" class="slm-cmdk-results"></div>
                <div class="slm-cmdk-footer">
                    <span><kbd class="slm-kbd">↑</kbd> <kbd class="slm-kbd">↓</kbd> navigate</span>
                    <span><kbd class="slm-kbd">↵</kbd> open</span>
                    <span class="ms-auto text-muted">SLM Universal Search</span>
                </div>
            </div>
        `;
        document.body.appendChild(cmdkBackdrop);
        cmdkInput = document.getElementById('slmCmdkInput');
        cmdkResults = document.getElementById('slmCmdkResults');

        cmdkBackdrop.addEventListener('click', (e) => {
            if (e.target === cmdkBackdrop) closeCommandPalette();
        });
        cmdkInput.addEventListener('input', () => {
            const q = cmdkInput.value.trim();
            renderCommandPalette(q, null);
            clearTimeout(cmdkDebounceTimer);
            if (q.length >= 2) {
                cmdkDebounceTimer = setTimeout(() => fetchUniversalSearch(q), 180);
            }
        });
        cmdkInput.addEventListener('keydown', (e) => {
            if (e.key === 'Escape') {
                e.preventDefault();
                closeCommandPalette();
            } else if (e.key === 'ArrowDown') {
                e.preventDefault();
                moveSelection(1);
            } else if (e.key === 'ArrowUp') {
                e.preventDefault();
                moveSelection(-1);
            } else if (e.key === 'Enter') {
                e.preventDefault();
                activateSelected();
            }
        });
    }

    function openCommandPalette() {
        ensureCommandPaletteDom();
        cmdkBackdrop.classList.remove('d-none');
        cmdkInput.value = '';
        cmdkSelectedIndex = 0;
        renderCommandPalette('', null);
        setTimeout(() => cmdkInput.focus(), 10);
    }

    function closeCommandPalette() {
        if (cmdkBackdrop) cmdkBackdrop.classList.add('d-none');
    }

    window.slmOpenCommandPalette = openCommandPalette;

    async function fetchUniversalSearch(query) {
        try {
            const resp = await fetch('/search/api?q=' + encodeURIComponent(query) + '&limit=5');
            if (!resp.ok) return;
            const data = await resp.json();
            if (cmdkInput && cmdkInput.value.trim() === query) {
                renderCommandPalette(query, data);
            }
        } catch (err) {
            // Keep static results visible
        }
    }

    function renderCommandPalette(query, serverData) {
        const needle = query.toLowerCase();
        const navMatches = STATIC_COMMANDS.filter(item =>
            !needle || item.title.toLowerCase().includes(needle) || item.subtitle.toLowerCase().includes(needle)
        ).slice(0, needle ? 6 : 10);

        cmdkFlatItems = [];
        let html = '';

        if (navMatches.length > 0) {
            html += `<div class="slm-cmdk-group-title">${needle ? 'Quick Navigation & Actions' : 'Quick Jump & Actions'}</div>`;
            for (const item of navMatches) {
                const idx = cmdkFlatItems.length;
                cmdkFlatItems.push(item);
                html += renderPaletteRow(idx, item.icon, item.title, item.subtitle, item.badge);
            }
        }

        if (serverData && Array.isArray(serverData.groups)) {
            for (const grp of serverData.groups) {
                html += `<div class="slm-cmdk-group-title"><i class="bi ${esc(grp.icon)} me-1"></i>${esc(grp.category)}</div>`;
                for (const hit of grp.items || []) {
                    const idx = cmdkFlatItems.length;
                    cmdkFlatItems.push(hit);
                    html += renderPaletteRow(idx, grp.icon, hit.title, hit.subtitle || '', hit.badge || '');
                }
            }
        } else if (needle.length >= 2) {
            html += `<div class="px-3 py-2 small text-muted"><span class="spinner-border spinner-border-sm me-2"></span>Searching SLM records...</div>`;
        }

        if (cmdkFlatItems.length === 0 && (!needle || serverData)) {
            html = `<div class="p-4 text-center text-muted small">No matches found for "${esc(query)}".</div>`;
        }

        cmdkSelectedIndex = Math.min(cmdkSelectedIndex, Math.max(0, cmdkFlatItems.length - 1));
        cmdkResults.innerHTML = html;
        highlightSelected();

        cmdkResults.querySelectorAll('.slm-cmdk-item').forEach(el => {
            el.addEventListener('mouseenter', () => {
                cmdkSelectedIndex = Number(el.dataset.idx);
                highlightSelected();
            });
            el.addEventListener('click', () => {
                cmdkSelectedIndex = Number(el.dataset.idx);
                activateSelected();
            });
        });
    }

    function renderPaletteRow(idx, icon, title, subtitle, badge) {
        return `<div class="slm-cmdk-item" data-idx="${idx}">
            <div class="d-flex align-items-center gap-2 overflow-hidden">
                <i class="bi ${esc(icon || 'bi-arrow-right-short')} text-primary"></i>
                <div class="text-truncate">
                    <div class="fw-semibold text-dark text-truncate">${esc(title)}</div>
                    ${subtitle ? `<div class="small text-muted text-truncate">${esc(subtitle)}</div>` : ''}
                </div>
            </div>
            ${badge ? `<span class="badge bg-light text-secondary border ms-2 flex-shrink-0">${esc(badge)}</span>` : ''}
        </div>`;
    }

    function moveSelection(delta) {
        if (cmdkFlatItems.length === 0) return;
        cmdkSelectedIndex = (cmdkSelectedIndex + delta + cmdkFlatItems.length) % cmdkFlatItems.length;
        highlightSelected();
    }

    function highlightSelected() {
        if (!cmdkResults) return;
        cmdkResults.querySelectorAll('.slm-cmdk-item').forEach(el => {
            const active = Number(el.dataset.idx) === cmdkSelectedIndex;
            el.classList.toggle('active', active);
            if (active) el.scrollIntoView({ block: 'nearest' });
        });
    }

    function activateSelected() {
        const item = cmdkFlatItems[cmdkSelectedIndex];
        if (!item) return;
        closeCommandPalette();
        if (typeof item.action === 'function') {
            item.action();
        } else if (item.url) {
            window.location.href = item.url;
        }
    }

    /* =========================================================================
       E1: GLOBAL LIVE SESSION TIMER & POMODORO DOCK
       ========================================================================= */
    let timerState = { active: false };
    let timerTickHandle = null;
    let timerOptionsCache = null;
    let timerDock = null;
    let timerPanel = null;
    let pomodoroNotified = false;

    function getPomodoroMinutes() {
        return Number(localStorage.getItem('slm_pomodoro_min') || '0');
    }

    function setPomodoroMinutes(min) {
        localStorage.setItem('slm_pomodoro_min', String(min));
        pomodoroNotified = false;
    }

    function ensureTimerDockDom() {
        if (timerDock) return;
        timerDock = document.createElement('div');
        timerDock.id = 'slmTimerDock';
        timerDock.className = 'slm-timer-dock';
        timerDock.innerHTML = `
            <div id="slmTimerPanel" class="slm-timer-popover d-none"></div>
            <div id="slmTimerPill" class="slm-timer-pill shadow"></div>
        `;
        document.body.appendChild(timerDock);
        timerPanel = document.getElementById('slmTimerPanel');
    }

    async function loadActiveTimer() {
        try {
            const resp = await fetch('/sessions/api/timer/active');
            if (!resp.ok) return;
            timerState = await resp.json();
            timerState._syncedAtMs = Date.now();
            renderTimerPill();
            startOrStopTick();
        } catch (err) {
            // Keep idle pill available
            renderTimerPill();
        }
    }

    function currentElapsedNetSeconds() {
        if (!timerState.active) return 0;
        if (timerState.paused) return timerState.elapsedNetSeconds || 0;
        const delta = Math.floor((Date.now() - (timerState._syncedAtMs || Date.now())) / 1000);
        return (timerState.elapsedNetSeconds || 0) + Math.max(0, delta);
    }

    function startOrStopTick() {
        if (timerTickHandle) {
            clearInterval(timerTickHandle);
            timerTickHandle = null;
        }
        if (timerState.active && !timerState.paused) {
            timerTickHandle = setInterval(() => {
                const sec = currentElapsedNetSeconds();
                const clockEl = document.getElementById('slmTimerClock');
                if (clockEl) clockEl.textContent = fmtHms(sec);
                updatePomodoroVisual(sec);
            }, 1000);
        }
    }

    function updatePomodoroVisual(sec) {
        const pomoMin = getPomodoroMinutes();
        const pomoBadge = document.getElementById('slmPomoBadge');
        if (!pomoBadge) return;
        if (pomoMin <= 0) {
            pomoBadge.classList.add('d-none');
            return;
        }
        pomoBadge.classList.remove('d-none');
        const targetSec = pomoMin * 60;
        const remaining = targetSec - (sec % targetSec);
        pomoBadge.textContent = `🍅 ${fmtHms(remaining)}`;
        if (sec >= targetSec && !pomodoroNotified) {
            pomodoroNotified = true;
            pomoBadge.classList.add('bg-danger', 'text-white');
            if ('Notification' in window && Notification.permission === 'granted') {
                new Notification('SLM Pomodoro Complete', {
                    body: `${pomoMin} min focus interval completed (${timerState.label || timerState.sessionType}).`
                });
            }
        }
    }

    function renderTimerPill() {
        ensureTimerDockDom();
        const pill = document.getElementById('slmTimerPill');
        if (!pill) return;

        if (!timerState.active) {
            pill.innerHTML = `
                <button type="button" class="btn btn-sm btn-primary rounded-pill px-3 fw-semibold" id="slmTimerOpenStartBtn" title="Start live session timer">
                    <i class="bi bi-stopwatch me-1"></i>Timer
                </button>
                <button type="button" class="btn btn-sm btn-light rounded-pill px-2 border ms-1" id="slmDockCmdkBtn" title="Search & Command Palette (Ctrl+K)">
                    <i class="bi bi-search"></i>
                </button>
            `;
            document.getElementById('slmTimerOpenStartBtn')?.addEventListener('click', () => openQuickStartWithType('CODING'));
            document.getElementById('slmDockCmdkBtn')?.addEventListener('click', openCommandPalette);
            return;
        }

        const sec = currentElapsedNetSeconds();
        const isPaused = Boolean(timerState.paused);
        pill.innerHTML = `
            <div class="d-flex align-items-center gap-2 bg-dark text-white rounded-pill px-3 py-2">
                <span class="badge ${isPaused ? 'bg-warning text-dark' : 'bg-success'} rounded-pill">${esc(timerState.sessionType || 'SESSION')}</span>
                <span id="slmTimerClock" class="font-monospace fw-bold">${fmtHms(sec)}</span>
                <span id="slmPomoBadge" class="badge bg-secondary d-none small"></span>
                <span class="small text-white-50 d-none d-md-inline text-truncate" style="max-width:140px;" title="${esc(timerState.label)}">${esc(timerState.label)}</span>
                <button type="button" class="btn btn-sm ${isPaused ? 'btn-success' : 'btn-outline-warning'} rounded-circle p-1 lh-1"
                        id="slmTimerPauseResumeBtn" title="${isPaused ? 'Resume timer' : 'Pause timer (tracks break)'}">
                    <i class="bi ${isPaused ? 'bi-play-fill' : 'bi-pause-fill'}"></i>
                </button>
                <button type="button" class="btn btn-sm btn-danger rounded-circle p-1 lh-1"
                        id="slmTimerStopOpenBtn" title="Stop and save session">
                    <i class="bi bi-stop-fill"></i>
                </button>
            </div>
        `;
        updatePomodoroVisual(sec);
        document.getElementById('slmTimerPauseResumeBtn')?.addEventListener('click', togglePauseResume);
        document.getElementById('slmTimerStopOpenBtn')?.addEventListener('click', openStopPopover);
    }

    async function ensureTimerOptions() {
        if (timerOptionsCache) return timerOptionsCache;
        try {
            const resp = await fetch('/sessions/api/timer/options');
            if (resp.ok) {
                timerOptionsCache = await resp.json();
            }
        } catch (err) {
            timerOptionsCache = {};
        }
        return timerOptionsCache || {};
    }

    async function openQuickStartWithType(defaultType) {
        ensureTimerDockDom();
        if (timerState.active) {
            openStopPopover();
            return;
        }
        const opts = await ensureTimerOptions();
        const pomo = getPomodoroMinutes();
        timerPanel.classList.remove('d-none');
        timerPanel.innerHTML = `
            <div class="d-flex justify-content-between align-items-center mb-2">
                <strong class="small text-uppercase text-muted"><i class="bi bi-stopwatch text-primary me-1"></i>Start Live Session</strong>
                <button type="button" class="btn-close btn-sm" id="slmTimerClosePanel"></button>
            </div>
            <div class="mb-2">
                <label class="form-label small fw-semibold mb-1">Session Type</label>
                <select id="slmStartType" class="form-select form-select-sm">
                    <option value="CODING">Coding</option>
                    <option value="WORKING">Working (Contract)</option>
                    <option value="LECTURE">University / Course Study</option>
                    <option value="LEARNING">Self-Paced Learning</option>
                    <option value="READING">Reading</option>
                    <option value="MEDITATION">Meditation</option>
                    <option value="SPORT">Sport</option>
                    <option value="GAMING">Gaming</option>
                </select>
            </div>
            <div class="mb-2 d-none" id="slmStartContextWrap">
                <label class="form-label small fw-semibold mb-1" id="slmStartContextLabel">Target</label>
                <select id="slmStartContextSelect" class="form-select form-select-sm"></select>
            </div>
            <div class="mb-2">
                <label class="form-label small fw-semibold mb-1">Project / Note (optional)</label>
                <input type="text" id="slmStartComment" class="form-control form-control-sm" placeholder="What are you working on?" />
            </div>
            <div class="mb-3">
                <label class="form-label small fw-semibold mb-1">Pomodoro Interval</label>
                <select id="slmStartPomodoro" class="form-select form-select-sm">
                    <option value="0" ${pomo === 0 ? 'selected' : ''}>Off (Stopwatch)</option>
                    <option value="25" ${pomo === 25 ? 'selected' : ''}>25 min Focus</option>
                    <option value="50" ${pomo === 50 ? 'selected' : ''}>50 min Deep Work</option>
                </select>
            </div>
            <div id="slmStartErr" class="small text-danger mb-2 d-none"></div>
            <button type="button" class="btn btn-sm btn-primary w-100 fw-semibold" id="slmStartSubmitBtn">
                <i class="bi bi-play-fill me-1"></i>Start Timer
            </button>
        `;

        const typeSel = document.getElementById('slmStartType');
        typeSel.value = defaultType || 'CODING';

        function syncContextDropdown() {
            const t = typeSel.value;
            const wrap = document.getElementById('slmStartContextWrap');
            const lbl = document.getElementById('slmStartContextLabel');
            const sel = document.getElementById('slmStartContextSelect');
            let items = null;
            let labelText = '';
            if (t === 'WORKING') { items = opts.workingContracts || []; labelText = 'Working Contract'; }
            else if (t === 'LECTURE') { items = opts.courses || []; labelText = 'Course'; }
            else if (t === 'READING') { items = opts.books || []; labelText = 'Book'; }
            else if (t === 'LEARNING') { items = opts.learningItems || []; labelText = 'Learning Item'; }
            else if (t === 'SPORT') { items = opts.sportTypes || []; labelText = 'Sport Type'; }
            else if (t === 'GAMING') { items = opts.games || []; labelText = 'Game'; }

            if (!items || items.length === 0) {
                wrap.classList.add('d-none');
                sel.innerHTML = '';
            } else {
                wrap.classList.remove('d-none');
                lbl.textContent = labelText;
                sel.innerHTML = items.map(it => `<option value="${esc(it.id)}">${esc(it.label)}</option>`).join('');
            }
        }
        syncContextDropdown();
        typeSel.addEventListener('change', syncContextDropdown);
        document.getElementById('slmTimerClosePanel').addEventListener('click', () => timerPanel.classList.add('d-none'));

        document.getElementById('slmStartSubmitBtn').addEventListener('click', async () => {
            const t = typeSel.value;
            const comment = document.getElementById('slmStartComment').value.trim();
            const ctxVal = document.getElementById('slmStartContextSelect').value;
            setPomodoroMinutes(Number(document.getElementById('slmStartPomodoro').value || '0'));

            const payload = { sessionType: t, comment: comment || null, project: t === 'CODING' ? (comment || 'General') : null };
            if (ctxVal) {
                if (t === 'WORKING') payload.workingContractId = ctxVal;
                else if (t === 'LECTURE') payload.courseId = Number(ctxVal);
                else if (t === 'READING') payload.bookId = Number(ctxVal);
                else if (t === 'LEARNING') payload.learningItemId = Number(ctxVal);
                else if (t === 'SPORT') payload.sportTypeId = Number(ctxVal);
                else if (t === 'GAMING') payload.gameId = Number(ctxVal);
            }

            try {
                const resp = await fetch('/sessions/api/timer/start', {
                    method: 'POST',
                    headers: getCsrfHeaders(),
                    body: JSON.stringify(payload)
                });
                const data = await resp.json();
                if (!resp.ok) {
                    const errEl = document.getElementById('slmStartErr');
                    errEl.textContent = data.message || 'Could not start timer.';
                    errEl.classList.remove('d-none');
                    return;
                }
                timerState = data;
                timerState._syncedAtMs = Date.now();
                timerPanel.classList.add('d-none');
                renderTimerPill();
                startOrStopTick();
            } catch (err) {
                const errEl = document.getElementById('slmStartErr');
                errEl.textContent = err.message;
                errEl.classList.remove('d-none');
            }
        });
    }

    async function togglePauseResume() {
        if (!timerState.active || !timerState.sessionId) return;
        const action = timerState.paused ? 'resume' : 'pause';
        try {
            const resp = await fetch(`/sessions/api/timer/${encodeURIComponent(timerState.sessionId)}/${action}`, {
                method: 'POST',
                headers: getCsrfHeaders()
            });
            if (!resp.ok) return;
            timerState = await resp.json();
            timerState._syncedAtMs = Date.now();
            renderTimerPill();
            startOrStopTick();
        } catch (err) {
            // ignore transient error
        }
    }

    function openStopPopover() {
        if (!timerState.active || !timerState.sessionId) return;
        timerPanel.classList.remove('d-none');
        timerPanel.innerHTML = `
            <div class="d-flex justify-content-between align-items-center mb-2">
                <strong class="small text-uppercase text-muted"><i class="bi bi-stop-circle text-danger me-1"></i>Finish Session</strong>
                <button type="button" class="btn-close btn-sm" id="slmTimerClosePanel"></button>
            </div>
            <div class="small mb-2 text-dark fw-semibold">${esc(timerState.label || timerState.sessionType)}</div>
            <div class="mb-2">
                <label class="form-label small fw-semibold mb-1">Focus / Quality Rating</label>
                <select id="slmStopRating" class="form-select form-select-sm">
                    <option value="">-- Optional --</option>
                    <option value="5">★★★★★ (5)</option>
                    <option value="4" selected>★★★★☆ (4)</option>
                    <option value="3">★★★☆☆ (3)</option>
                    <option value="2">★★☆☆☆ (2)</option>
                    <option value="1">★☆☆☆☆ (1)</option>
                </select>
            </div>
            <div class="mb-3">
                <label class="form-label small fw-semibold mb-1">Outcome / Note</label>
                <input type="text" id="slmStopOutcome" class="form-control form-control-sm" value="${esc(timerState.comment || '')}" placeholder="Summary of what you accomplished..." />
            </div>
            <button type="button" class="btn btn-sm btn-danger w-100 fw-semibold" id="slmStopConfirmBtn">
                <i class="bi bi-check2-circle me-1"></i>Stop &amp; Save Session
            </button>
        `;
        document.getElementById('slmTimerClosePanel').addEventListener('click', () => timerPanel.classList.add('d-none'));
        document.getElementById('slmStopConfirmBtn').addEventListener('click', async () => {
            const ratingVal = document.getElementById('slmStopRating').value;
            const outcome = document.getElementById('slmStopOutcome').value.trim();
            try {
                const resp = await fetch(`/sessions/api/timer/${encodeURIComponent(timerState.sessionId)}/stop`, {
                    method: 'POST',
                    headers: getCsrfHeaders(),
                    body: JSON.stringify({
                        focusRating: ratingVal ? Number(ratingVal) : null,
                        outcomeSummary: outcome || null,
                        comment: outcome || null
                    })
                });
                if (!resp.ok) return;
                timerState = { active: false };
                pomodoroNotified = false;
                timerPanel.classList.add('d-none');
                renderTimerPill();
                startOrStopTick();
            } catch (err) {
                // ignore
            }
        });
    }

    document.addEventListener('keydown', (e) => {
        if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
            e.preventDefault();
            if (cmdkBackdrop && !cmdkBackdrop.classList.contains('d-none')) {
                closeCommandPalette();
            } else {
                openCommandPalette();
            }
        }
    });

    document.addEventListener('DOMContentLoaded', () => {
        ensureTimerDockDom();
        loadActiveTimer();
    });
})();
