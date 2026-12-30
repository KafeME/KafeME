/* ==========================================================================
   KafeME Store — App Store WebView Frontend & KafeMEBridge Integration
   ========================================================================== */

(() => {
  'use strict';

  const DEFAULT_REPO = 'KafeME/KafeME-DB';
  const DEFAULT_BRANCH = 'main';
  const RAW_BASE = `https://raw.githubusercontent.com/${DEFAULT_REPO}/${DEFAULT_BRANCH}/`;
  const CDN_BASE = `https://cdn.jsdelivr.net/gh/${DEFAULT_REPO}@${DEFAULT_BRANCH}/`;
  // Set this to your deployed Netlify admin domain (e.g. 'https://kafeme-admin.netlify.app/')
  const ADMIN_PORTAL_URL = 'https://kafeme-admin.netlify.app/';

  const state = {
    catalog: null,
    assetBase: '',
    games: [],
    selectedCategory: 'All',
    selectedResolution: 'all', // 'all' | '240x320' | '320x240'
    searchQuery: '',
    searchOpen: false,
    activeGame: null,
    activeVariantIndex: 0,
    installedGames: [], // [{ id, title, resolutionKey, version, vendor }]
    downloadingKeys: new Set(),
    style: 'kafeme', // 'kafeme' | 'liquid_glass'
    theme: 'dark',   // 'dark' | 'light'
    accentHex: '',
    pureBlack: false,
    showNsfw: false,
    isEmbedded: false,
    activeNavTab: 'store',
    heroIndex: 0,
    savedScrollY: 0,
  };

  const dom = {};

  function $(id) {
    return document.getElementById(id);
  }

  function cacheDom() {
    dom.stickyTopbar = $('stickyTopbar');
    dom.stickyStyleBtn = $('stickyStyleBtn');
    dom.stickyStyleLabel = $('stickyStyleLabel');
    dom.headerKicker = $('headerKicker');
    dom.headerTitle = $('headerTitle');
    dom.refreshBtn = $('refreshBtn');
    dom.prefsBtn = $('prefsBtn');
    dom.inlineSearchInput = $('inlineSearchInput');
    dom.inlineSearchClear = $('inlineSearchClear');
    dom.browseFeed = $('browseFeed');
    dom.loadingSkeleton = $('loadingSkeleton');
    dom.errorState = $('errorState');
    dom.errorTitle = $('errorTitle');
    dom.errorBody = $('errorBody');
    dom.retryLoadBtn = $('retryLoadBtn');
    dom.storeContent = $('storeContent');
    dom.featuredSection = $('featuredSection');
    dom.featuredTrack = $('featuredTrack');
    dom.carouselDots = $('carouselDots');
    dom.categoryChips = $('categoryChips');
    dom.catalogSectionTitle = $('catalogSectionTitle');
    dom.catalogCount = $('catalogCount');
    dom.topGamesList = $('topGamesList');
    dom.editorialSection = $('editorialSection');
    dom.editorialTrack = $('editorialTrack');
    dom.searchResultsSection = $('searchResultsSection');
    dom.searchResultsTitle = $('searchResultsTitle');
    dom.searchResultsCount = $('searchResultsCount');
    dom.searchResultsList = $('searchResultsList');
    dom.searchEmptyState = $('searchEmptyState');
    dom.detailPage = $('detailPage');
    dom.detailTopbar = $('detailTopbar');
    dom.detailTopbarIcon = $('detailTopbarIcon');
    dom.detailTopbarTitle = $('detailTopbarTitle');
    dom.detailTopbarGetBtn = $('detailTopbarGetBtn');
    dom.detailBackBtn = $('detailBackBtn');
    dom.detailBanner = $('detailBanner');
    dom.detailIcon = $('detailIcon');
    dom.detailTitle = $('detailTitle');
    dom.detailSubtitle = $('detailSubtitle');
    dom.detailVendor = $('detailVendor');
    dom.detailGetBtn = $('detailGetBtn');
    dom.detailHqBadge = $('detailHqBadge');
    dom.detailVariantControl = $('detailVariantControl');
    dom.detailStats = $('detailStats');
    dom.detailLinkedSymbianSection = $('detailLinkedSymbianSection');
    dom.detailLinkedSymbianList = $('detailLinkedSymbianList');
    dom.detailScreenshotsSection = $('detailScreenshotsSection');
    dom.detailScreenshots = $('detailScreenshots');
    dom.detailDescription = $('detailDescription');
    dom.detailWhatsNewSection = $('detailWhatsNewSection');
    dom.detailVersionBadge = $('detailVersionBadge');
    dom.detailWhatsNew = $('detailWhatsNew');
    dom.detailInfoTable = $('detailInfoTable');
    dom.prefsBackdrop = $('prefsBackdrop');
    dom.prefsCloseBtn = $('prefsCloseBtn');
    dom.styleSegmented = $('styleSegmented');
    dom.themeSegmented = $('themeSegmented');
    dom.toast = $('storeToast');
    dom.lgNavRow = $('lgNavRow');
    dom.lgTabCapsule = $('lgTabCapsule');
    dom.lgDropletLens = $('lgDropletLens');
    dom.lgSearchTrigger = $('lgSearchTrigger');
    dom.lgSearchInput = $('lgSearchInput');
    dom.lgSearchClose = $('lgSearchClose');
    dom.adminPortalLink = $('adminPortalLink');
    dom.repoLink = $('repoLink');
  }

  /* --------------------------------------------------------------------------
     Theme, Style & Bridge Configuration
     -------------------------------------------------------------------------- */
  function readInitialConfig() {
    const params = new URLSearchParams(window.location.search);
    const hasBridge = typeof window.KafeMEBridge !== 'undefined';
    state.isEmbedded = params.get('embedded') === '1' || hasBridge;

    if (hasBridge && typeof window.KafeMEBridge.getThemeConfig === 'function') {
      try {
        const cfg = JSON.parse(window.KafeMEBridge.getThemeConfig());
        applyConfig(cfg);
        refreshInstalledFromBridge();
        return;
      } catch (_) {}
    }

    const savedStyle = localStorage.getItem('kafeme_store_style');
    const savedTheme = localStorage.getItem('kafeme_store_theme');
    applyConfig({
      style: params.get('style') || savedStyle || 'kafeme',
      theme: params.get('theme') || savedTheme || 'dark',
      accentHex: params.get('accent') || '',
      pureBlack: params.get('pureBlack') === '1',
      isEmbedded: state.isEmbedded,
      topInsetPx: params.get('topInset') ? Number(params.get('topInset')) : null,
      bottomInsetPx: params.get('bottomInset') ? Number(params.get('bottomInset')) : null,
    });
  }

  function applyConfig(cfg = {}) {
    if (cfg.style === 'liquid_glass' || cfg.style === 'kafeme') {
      state.style = cfg.style;
      document.documentElement.setAttribute('data-style', cfg.style);
      if (!state.isEmbedded) {
        try { localStorage.setItem('kafeme_store_style', cfg.style); } catch (_) {}
      }
    }
    if (cfg.theme === 'light' || cfg.theme === 'dark') {
      state.theme = cfg.theme;
      document.documentElement.setAttribute('data-theme', cfg.theme);
      if (!state.isEmbedded) {
        try { localStorage.setItem('kafeme_store_theme', cfg.theme); } catch (_) {}
      }
    }
    if (typeof cfg.isEmbedded === 'boolean') {
      state.isEmbedded = cfg.isEmbedded;
    }
    document.body.classList.toggle('is-embedded', state.isEmbedded);

    if (typeof cfg.progressiveBlur === 'boolean') {
      state.progressiveBlur = cfg.progressiveBlur;
    } else if (typeof state.progressiveBlur !== 'boolean') {
      state.progressiveBlur = true;
    }
    const effectiveBlur = state.style === 'liquid_glass' ? true : state.progressiveBlur;
    document.documentElement.setAttribute('data-progressive-blur', effectiveBlur ? 'on' : 'off');

    if (typeof cfg.pureBlack === 'boolean') {
      state.pureBlack = cfg.pureBlack;
      if (cfg.pureBlack && state.theme === 'dark') {
        document.documentElement.style.setProperty('--bg', '#000000');
      } else {
        document.documentElement.style.removeProperty('--bg');
      }
    }

    if (cfg.accentHex && /^#[0-9a-fA-F]{6}$/.test(cfg.accentHex)) {
      state.accentHex = cfg.accentHex;
      document.documentElement.style.setProperty('--primary', cfg.accentHex);
      document.documentElement.style.setProperty('--get-fg', cfg.accentHex);
      document.documentElement.style.setProperty('--get-bg-active', cfg.accentHex);
      document.documentElement.style.setProperty('--chip-active-bg', cfg.accentHex);
      document.documentElement.style.setProperty('--chip-active-fg', '#ffffff');
    } else if (cfg.accentHex === '') {
      state.accentHex = '';
      ['--primary', '--get-fg', '--get-bg-active', '--chip-active-bg', '--chip-active-fg'].forEach((k) => {
        document.documentElement.style.removeProperty(k);
      });
    }

    if (typeof cfg.topInsetPx === 'number' && cfg.topInsetPx >= 0) {
      document.documentElement.style.setProperty('--safe-top', `${cfg.topInsetPx}px`);
    }
    if (typeof cfg.bottomInsetPx === 'number' && cfg.bottomInsetPx >= 0) {
      document.documentElement.style.setProperty('--safe-bottom', `${cfg.bottomInsetPx}px`);
    }
    if (typeof cfg.endInsetPx === 'number' && cfg.endInsetPx >= 0) {
      document.documentElement.style.setProperty('--safe-end', `${cfg.endInsetPx}px`);
    }
    if (typeof cfg.isWideLayout === 'boolean') {
      document.documentElement.dataset.wideLayout = cfg.isWideLayout ? 'true' : 'false';
    }
    if (typeof cfg.isLandscape === 'boolean') {
      document.documentElement.dataset.landscape = cfg.isLandscape ? 'true' : 'false';
    } else if (typeof cfg.isWideLayout === 'boolean') {
      document.documentElement.dataset.landscape = cfg.isWideLayout ? 'true' : 'false';
    }
    if (typeof cfg.hasActiveDownloads === 'boolean') {
      state.hasActiveDownloads = cfg.hasActiveDownloads;
      document.documentElement.dataset.activeDownloads =
        (state.hasActiveDownloads || state.downloadingKeys.size > 0) ? 'true' : 'false';
    }
    if (typeof cfg.showNsfw === 'boolean' && cfg.showNsfw !== state.showNsfw) {
      state.showNsfw = cfg.showNsfw;
      if (state.games.length) {
        if (!state.showNsfw && state.activeGame && isNsfwGame(state.activeGame)) {
          closeGameDetail();
        }
        renderAll();
      }
    }

    const metaTheme = document.querySelector('meta[name="theme-color"]');
    if (metaTheme) {
      metaTheme.setAttribute(
        'content',
        state.theme === 'light'
          ? (state.style === 'liquid_glass' ? '#e6e6ec' : '#f6f6fb')
          : (state.style === 'liquid_glass' || state.pureBlack ? '#000000' : '#111217')
      );
    }

    dom.stickyStyleLabel.textContent = state.style === 'liquid_glass' ? 'Liquid Glass' : 'KafeME';
    updatePrefsSegmented();
    updateDropletPosition(state.activeNavTab === 'home' ? 0 : state.activeNavTab === 'settings' ? 1 : 2);
  }

  function updatePrefsSegmented() {
    dom.styleSegmented.querySelectorAll('.seg-btn').forEach((btn) => {
      btn.classList.toggle('active', btn.dataset.setStyle === state.style);
    });
    dom.themeSegmented.querySelectorAll('.seg-btn').forEach((btn) => {
      btn.classList.toggle('active', btn.dataset.setTheme === state.theme);
    });
  }

  function refreshInstalledFromBridge() {
    if (typeof window.KafeMEBridge?.getInstalledGames !== 'function') return;
    try {
      const parsed = JSON.parse(window.KafeMEBridge.getInstalledGames());
      if (Array.isArray(parsed)) {
        state.installedGames = parsed;
      }
    } catch (_) {}
  }

  /* --------------------------------------------------------------------------
     Data Loading (Relative on Web / Live GitHub Raw inside Android WebView)
     -------------------------------------------------------------------------- */
  function resolveAssetUrl(url) {
    if (!url) return '';
    if (url.startsWith('data:')) return url;
    const full = /^https?:\/\//i.test(url) ? url : state.assetBase + url.replace(/^\//, '');
    const ver = state.catalog?.updatedAt;
    if (!ver) return full;
    const sep = full.includes('?') ? '&' : '?';
    return `${full}${sep}v=${encodeURIComponent(ver)}`;
  }

  function resolveDownloadUrl(path) {
    if (!path) return '';
    if (/^https?:\/\//i.test(path)) return path;
    const base = /^https:\/\/raw\.githubusercontent\.com\//i.test(state.assetBase)
      ? state.assetBase
      : RAW_BASE;
    return base + path.replace(/^\//, '');
  }

  function isLocalhostAppAsset() {
    return location.hostname === 'appassets.androidplatform.net' || location.protocol === 'file:';
  }

  async function fetchJsonWithTimeout(url, timeoutMs = 8000) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    try {
      const res = await fetch(url, { signal: controller.signal, cache: 'no-store' });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      return await res.json();
    } finally {
      clearTimeout(timer);
    }
  }

  function resolveLiveAssetBaseAsync(timeoutMs = 3000) {
    return new Promise((resolve) => {
      if (typeof window.KafeMEBridge?.requestLiveAssetBase === 'function') {
        let settled = false;
        const timer = setTimeout(() => {
          if (!settled) {
            settled = true;
            window.__kafemeLiveBaseCb = null;
            resolve('');
          }
        }, timeoutMs);
        window.__kafemeLiveBaseCb = (res) => {
          if (settled) return;
          settled = true;
          clearTimeout(timer);
          window.__kafemeLiveBaseCb = null;
          if (typeof res === 'string' && /^https:\/\/raw\.githubusercontent\.com\/KafeME\/KafeME-DB\/[0-9a-f]{40}\/$/i.test(res)) {
            resolve(res);
          } else {
            resolve('');
          }
        };
        try {
          window.KafeMEBridge.requestLiveAssetBase();
        } catch (_) {
          if (!settled) {
            settled = true;
            clearTimeout(timer);
            window.__kafemeLiveBaseCb = null;
            resolve('');
          }
        }
        return;
      }
      resolve('');
    });
  }

  async function loadCatalog() {
    dom.loadingSkeleton.classList.remove('hidden');
    dom.errorState.classList.add('hidden');
    dom.storeContent.classList.add('hidden');

    const liveCommitBase = await resolveLiveAssetBaseAsync();

    const bust = `t=${Date.now()}`;
    const candidates = isLocalhostAppAsset()
      ? [
          ...(liveCommitBase ? [{ url: `${liveCommitBase}catalog.json`, base: liveCommitBase }] : []),
          { url: `${RAW_BASE}catalog.json?${bust}`, base: RAW_BASE },
          { url: `${CDN_BASE}catalog.json?${bust}`, base: CDN_BASE },
          { url: `./catalog.json?${bust}`, base: '' },
        ]
      : [
          { url: `./catalog.json?${bust}`, base: '' },
          { url: `${RAW_BASE}catalog.json?${bust}`, base: RAW_BASE },
          { url: `${CDN_BASE}catalog.json?${bust}`, base: CDN_BASE },
        ];

    let loaded = null;
    let lastError = null;
    for (const c of candidates) {
      try {
        const json = await fetchJsonWithTimeout(c.url);
        if (json && Array.isArray(json.games)) {
          loaded = { data: json, base: c.base };
          break;
        }
      } catch (err) {
        lastError = err;
      }
    }

    dom.loadingSkeleton.classList.add('hidden');

    if (!loaded) {
      dom.errorState.classList.remove('hidden');
      dom.errorBody.textContent = lastError
        ? `Could not reach catalog (${lastError.message}). Make sure KafeME/KafeME-DB is reachable.`
        : 'Check your connection and try again.';
      return;
    }

    state.catalog = loaded.data;
    state.assetBase = loaded.base;
    state.games = loaded.data.games;
    refreshInstalledFromBridge();
    renderAll();
    dom.storeContent.classList.remove('hidden');
    if (location.hash.startsWith('#game/')) {
      const gid = decodeURIComponent(location.hash.slice(6));
      openGameDetail(gid, true);
    }
  }

  /* --------------------------------------------------------------------------
     Matching & Install State Helpers
     -------------------------------------------------------------------------- */
  function normalizeTitle(s) {
    return String(s || '')
      .toLowerCase()
      .replace(/[’'`_]/g, '')
      .replace(/[^a-z0-9]+/g, ' ')
      .trim();
  }

  const HIGH_RES_CAT = '__high_res__';

  function isSymbianGame(game) {
    return String(game?.platform || '').toLowerCase() === 'symbian';
  }

  function isNsfwGame(game) {
    if (!game) return false;
    return Boolean(game.nsfw) || String(game.ageRating || '').trim() === '18+';
  }

  function visibleGames() {
    return state.showNsfw ? state.games : state.games.filter((g) => !isNsfwGame(g));
  }

  function symbianDeviceLabel(variant) {
    const res = String(variant?.resolution || '').toLowerCase().replace('×', 'x');
    const ori = String(variant?.orientation || '').toLowerCase();
    return (res === '320x240' || ori === 'landscape') ? 'Nokia E71' : 'Nokia N95';
  }

  function findInstalledVariant(game, variant) {
    const targetTitle = normalizeTitle(game.title);
    const targetRes = variant.resolution === '320x240' ? 'LANDSCAPE_320X240' : 'PORTRAIT_240X320';
    if (isSymbianGame(game)) {
      const multi = (game.variants || []).length > 1;
      return state.installedGames.find((inst) => (
        String(inst.platform || '').toLowerCase() === 'symbian' &&
        normalizeTitle(inst.title) === targetTitle &&
        (!multi || !inst.resolutionKey || inst.resolutionKey === targetRes)
      ));
    }
    return state.installedGames.find((inst) => {
      if (String(inst.platform || '').toLowerCase() === 'symbian') return false;
      const sameTitle = normalizeTitle(inst.title) === targetTitle ||
        normalizeTitle(inst.title) === normalizeTitle(variant.fileName?.replace(/\.jar$/i, ''));
      return sameTitle && inst.resolutionKey === targetRes;
    });
  }

  function isGameAnyInstalled(game) {
    return (game.variants || []).some((v) => Boolean(findInstalledVariant(game, v)));
  }

  function variantKey(game, variant) {
    return `${game.id}::${variant.resolution}`;
  }

  function isGameDownloading(game) {
    return (game.variants || []).some((v) => state.downloadingKeys.has(variantKey(game, v)));
  }

  function preferredVariant(game) {
    const variants = game.variants || [];
    if (state.selectedResolution !== 'all') {
      const match = variants.find((v) => v.resolution === state.selectedResolution);
      if (match) return match;
    }
    return variants.find((v) => v.orientation === 'portrait') || variants[0];
  }

  function formatBytes(bytes) {
    if (!bytes || bytes <= 0) return '—';
    if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  }

  function formatCount(n) {
    if (!n) return 'New';
    if (n >= 1000) return `${(n / 1000).toFixed(1).replace(/\.0$/, '')}K`;
    return String(n);
  }

  function escapeHtml(str) {
    return String(str || '').replace(/[&<>"']/g, (ch) => ({
      '&': '&amp;',
      '<': '&lt;',
      '>': '&gt;',
      '"': '&quot;',
      "'": '&#39;',
    }[ch]));
  }

  function getActionState(game, variant) {
    if (variant && state.downloadingKeys.has(variantKey(game, variant))) return 'downloading';
    if (variant && findInstalledVariant(game, variant)) return 'open';
    return 'get';
  }

  /* --------------------------------------------------------------------------
     Rendering
     -------------------------------------------------------------------------- */
  function renderAll() {
    renderHeaderDate();
    renderFeatured();
    renderFilterChips();
    renderCatalogList();
    renderEditorialShelf();
    if (state.searchQuery.trim()) {
      renderSearchResults();
    }
    if (state.activeGame) {
      const updated = state.games.find((g) => g.id === state.activeGame.id);
      if (updated) {
        state.activeGame = updated;
        renderDetailContent();
      }
    }
  }

  function renderHeaderDate() {
    const now = new Date();
    const formatted = now.toLocaleDateString('en-US', {
      weekday: 'long',
      month: 'long',
      day: 'numeric',
    });
    dom.headerKicker.textContent = formatted.toUpperCase();
  }

  function renderFeatured() {
    const j2meGames = visibleGames().filter((g) => !isSymbianGame(g));
    const featured = j2meGames.filter((g) => g.featured);
    const list = featured.length ? featured : j2meGames.slice(0, 3);
    dom.featuredSection.classList.toggle('hidden', list.length === 0);

    dom.featuredTrack.innerHTML = list.map((game) => {
      const v = preferredVariant(game);
      const actState = getActionState(game, v);
      const btnLabel = actState === 'open' ? 'OPEN' : actState === 'downloading' ? '<span class="btn-spinner"></span>' : 'GET';
      const btnCls = `get-btn hero-get${actState === 'open' ? ' open' : ''}${actState === 'downloading' ? ' downloading' : ''}`;
      return `
        <article class="hero-card" data-game-id="${escapeHtml(game.id)}">
          <img class="hero-bg" src="${escapeHtml(resolveAssetUrl(game.bannerUrl || game.iconUrl))}" alt="${escapeHtml(game.title)}" loading="eager" />
          <div class="hero-scrim"></div>
          <div class="hero-top-copy">
            <span class="hero-kicker">${escapeHtml(game.featuredTag || 'FEATURED')}</span>
            <h2 class="hero-headline">${escapeHtml(game.featuredHeadline || game.subtitle)}</h2>
          </div>
          <div class="hero-footer">
            <img class="hero-app-icon" src="${escapeHtml(resolveAssetUrl(game.iconUrl))}" alt="" />
            <div class="hero-app-meta">
              <p class="hero-app-title">${escapeHtml(game.title)}</p>
              <p class="hero-app-sub">${escapeHtml(game.category)} · ${escapeHtml(game.vendor)}</p>
            </div>
            <button type="button" class="${btnCls}" data-action-game="${escapeHtml(game.id)}" data-action-res="${escapeHtml(v?.resolution || '')}">${btnLabel}</button>
          </div>
        </article>
      `;
    }).join('');

    dom.carouselDots.innerHTML = list.map((_, i) => (
      `<button type="button" class="carousel-dot${i === state.heroIndex ? ' active' : ''}" data-dot="${i}" aria-label="Slide ${i + 1}"></button>`
    )).join('');

    dom.featuredTrack.querySelectorAll('.hero-card').forEach((card) => {
      card.addEventListener('click', (e) => {
        if (e.target.closest('[data-action-game]')) return;
        openGameDetail(card.dataset.gameId);
      });
    });

    dom.featuredTrack.querySelectorAll('[data-action-game]').forEach((btn) => {
      btn.addEventListener('click', (e) => {
        e.stopPropagation();
        handlePrimaryAction(btn.dataset.actionGame, btn.dataset.actionRes);
      });
    });

    dom.carouselDots.querySelectorAll('.carousel-dot').forEach((dot) => {
      dot.addEventListener('click', () => {
        const idx = Number(dot.dataset.dot);
        const card = dom.featuredTrack.children[idx];
        if (card) card.scrollIntoView({ behavior: 'smooth', inline: 'center', block: 'nearest' });
      });
    });
  }

  function renderFilterChips() {
    const j2meCategories = [...new Set(visibleGames().filter((g) => !isSymbianGame(g)).map((g) => g.category).filter(Boolean))];
    const resChips = [
      { key: '240x320', label: '240×320' },
      { key: '320x240', label: '320×240' },
    ];

    const leadingHtml = `
      <button type="button" class="filter-chip${state.selectedCategory === 'All' ? ' active' : ''}" data-cat="All">All</button>
      <button type="button" class="filter-chip-hires${state.selectedCategory === HIGH_RES_CAT ? ' active' : ''}" data-cat="${HIGH_RES_CAT}">High Res</button>
    `;

    const html = leadingHtml + j2meCategories.map((cat) => (
      `<button type="button" class="filter-chip${state.selectedCategory === cat ? ' active' : ''}" data-cat="${escapeHtml(cat)}">${escapeHtml(cat)}</button>`
    )).join('') + (state.selectedCategory === HIGH_RES_CAT ? '' : resChips.map((r) => (
      `<button type="button" class="filter-chip${state.selectedResolution === r.key ? ' active' : ''}" data-res="${r.key}">${r.label}</button>`
    )).join(''));

    dom.categoryChips.innerHTML = html;
    dom.categoryChips.querySelectorAll('[data-cat]').forEach((btn) => {
      btn.addEventListener('click', () => {
        state.selectedCategory = btn.dataset.cat;
        renderFilterChips();
        renderCatalogList();
      });
    });
    dom.categoryChips.querySelectorAll('[data-res]').forEach((btn) => {
      btn.addEventListener('click', () => {
        state.selectedResolution = state.selectedResolution === btn.dataset.res ? 'all' : btn.dataset.res;
        renderFilterChips();
        renderCatalogList();
        renderFeatured();
      });
    });
  }

  function filteredCatalogGames() {
    const pool = visibleGames();
    if (state.selectedCategory === HIGH_RES_CAT) {
      return pool.filter((g) => isSymbianGame(g));
    }
    return pool.filter((g) => {
      if (isSymbianGame(g)) return false;
      if (state.selectedCategory !== 'All' && g.category !== state.selectedCategory) return false;
      if (state.selectedResolution !== 'all') {
        return (g.variants || []).some((v) => v.resolution === state.selectedResolution);
      }
      return true;
    });
  }

  function buildAppRowHtml(game) {
    const v = preferredVariant(game);
    const anyInstalled = isGameAnyInstalled(game);
    const actState = isGameDownloading(game) ? 'downloading' : (findInstalledVariant(game, v) || anyInstalled ? 'open' : 'get');
    const btnLabel = actState === 'open' ? 'OPEN' : actState === 'downloading' ? '<span class="btn-spinner"></span>' : 'GET';
    const btnCls = `get-btn${actState === 'open' ? ' open' : ''}${actState === 'downloading' ? ' downloading' : ''}`;
    const nsfwBadge = isNsfwGame(game) ? `<span class="nsfw-badge">18+</span>` : '';
    const badges = isSymbianGame(game)
      ? `<span class="symbian-badge">Symbian ${escapeHtml((game.variants || []).length > 1 ? 'N95 / E71' : symbianDeviceLabel(v).replace('Nokia ', ''))}</span>${nsfwBadge}`
      : (game.variants || []).map((vr) => (
          `<span class="res-badge">${escapeHtml(vr.resolution.replace('x', '×'))}</span>`
        )).join('') + nsfwBadge;

    return `
      <div class="app-row" data-game-id="${escapeHtml(game.id)}">
        <img class="app-row-icon" src="${escapeHtml(resolveAssetUrl(game.iconUrl))}" alt="${escapeHtml(game.title)}" loading="lazy" />
        <div class="app-row-meta">
          <h3 class="app-row-title">${escapeHtml(game.title)}</h3>
          <p class="app-row-sub">${escapeHtml(game.subtitle || game.vendor)}</p>
          <div class="app-row-badges">
            ${badges}
            <span class="rating-inline">★ ${Number(game.rating || 4.8).toFixed(1)}</span>
          </div>
        </div>
        <button type="button" class="${btnCls}" data-action-game="${escapeHtml(game.id)}" data-action-res="${escapeHtml(v?.resolution || '')}">${btnLabel}</button>
      </div>
    `;
  }

  function wireAppListEvents(container) {
    container.querySelectorAll('.app-row').forEach((row) => {
      row.addEventListener('click', (e) => {
        if (e.target.closest('[data-action-game]')) return;
        openGameDetail(row.dataset.gameId);
      });
    });
    container.querySelectorAll('[data-action-game]').forEach((btn) => {
      btn.addEventListener('click', (e) => {
        e.stopPropagation();
        handlePrimaryAction(btn.dataset.actionGame, btn.dataset.actionRes);
      });
    });
  }

  function renderCatalogList() {
    const games = filteredCatalogGames();
    const isHighRes = state.selectedCategory === HIGH_RES_CAT;
    dom.catalogSectionTitle.textContent = isHighRes
      ? 'High Res'
      : state.selectedCategory === 'All'
        ? 'Top Classics'
        : state.selectedCategory;
    dom.catalogCount.textContent = `${games.length} ${games.length === 1 ? 'game' : 'games'}`;
    dom.topGamesList.innerHTML = games.length
      ? games.map(buildAppRowHtml).join('')
      : isHighRes
        ? `<div class="empty-state"><h3>No High Res games yet</h3><p>Symbian S60v3 games published via the Admin portal will appear here.</p></div>`
        : `<div class="empty-state"><h3>No games in this filter</h3><p>Try choosing another category or resolution.</p></div>`;
    wireAppListEvents(dom.topGamesList);
  }

  function renderEditorialShelf() {
    const games = visibleGames().filter((g) => !isSymbianGame(g)).reverse();
    dom.editorialSection.classList.toggle('hidden', games.length === 0);
    dom.editorialTrack.innerHTML = games.map((g) => `
      <article class="editorial-card" data-game-id="${escapeHtml(g.id)}">
        <img class="editorial-thumb" src="${escapeHtml(resolveAssetUrl(g.bannerUrl || g.iconUrl))}" alt="${escapeHtml(g.title)}" loading="lazy" />
        <div class="editorial-copy">
          <span class="editorial-kicker">${escapeHtml(g.releaseYear || 'CLASSIC')} · ${escapeHtml(g.category)}</span>
          <h3 class="editorial-title">${escapeHtml(g.title)}</h3>
          <p class="editorial-sub">${escapeHtml(g.subtitle || g.vendor)}</p>
        </div>
      </article>
    `).join('');
    dom.editorialTrack.querySelectorAll('.editorial-card').forEach((card) => {
      card.addEventListener('click', () => openGameDetail(card.dataset.gameId));
    });
  }

  function renderSearchResults() {
    const q = state.searchQuery.trim().toLowerCase();
    const isSearching = q.length > 0;
    dom.searchResultsSection.classList.toggle('hidden', !isSearching);
    dom.browseFeed.classList.toggle('hidden', isSearching);
    if (!isSearching) return;

    // Symbian games do not appear in search — only inside the High Res tab and linked JAR pages
    const matches = visibleGames().filter((g) => {
      if (isSymbianGame(g)) return false;
      const hay = [
        g.title,
        g.subtitle,
        g.vendor,
        g.category,
        g.description,
        ...(g.variants || []).map((v) => `${v.resolution} ${v.orientation}`),
      ].join(' ').toLowerCase();
      return hay.includes(q);
    });

    dom.searchResultsTitle.textContent = `Results for “${state.searchQuery.trim()}”`;
    dom.searchResultsCount.textContent = `${matches.length}`;
    dom.searchResultsList.innerHTML = matches.map(buildAppRowHtml).join('');
    dom.searchEmptyState.classList.toggle('hidden', matches.length > 0);
    wireAppListEvents(dom.searchResultsList);
  }

  /* --------------------------------------------------------------------------
     Game Detail Page (separate full-screen view)
     -------------------------------------------------------------------------- */
  function openGameDetail(gameId, fromHash = false) {
    const game = state.games.find((g) => g.id === gameId);
    if (!game) return;
    if (!state.activeGame) {
      state.savedScrollY = window.scrollY || 0;
    }
    state.activeGame = game;
    const pref = preferredVariant(game);
    const idx = Math.max(0, (game.variants || []).findIndex((v) => v.resolution === pref?.resolution));
    state.activeVariantIndex = idx;
    renderDetailContent();
    document.body.classList.add('is-detail-open');
    dom.detailPage.classList.remove('hidden');
    dom.detailPage.setAttribute('aria-hidden', 'false');
    dom.detailTopbar.classList.remove('scrolled');
    window.scrollTo({ top: 0, behavior: 'instant' });
    if (!fromHash && !state.isEmbedded) {
      try {
        history.pushState({ gameId }, '', `#game/${encodeURIComponent(gameId)}`);
      } catch (_) {}
    }
  }

  function closeGameDetail(fromHistory = false) {
    if (!state.activeGame && dom.detailPage.classList.contains('hidden')) return;
    dom.detailPage.classList.add('hidden');
    dom.detailPage.setAttribute('aria-hidden', 'true');
    document.body.classList.remove('is-detail-open');
    dom.detailTopbar.classList.remove('scrolled');
    state.activeGame = null;
    window.scrollTo({ top: state.savedScrollY || 0, behavior: 'instant' });
    if (!fromHistory && !state.isEmbedded && location.hash.startsWith('#game/')) {
      try {
        history.replaceState(null, '', location.pathname + location.search);
      } catch (_) {}
    }
  }

  function renderDetailContent() {
    const game = state.activeGame;
    if (!game) return;
    const variants = game.variants || [];
    const variant = variants[state.activeVariantIndex] || variants[0];
    if (!variant) return;

    dom.detailBanner.src = resolveAssetUrl(game.bannerUrl || game.iconUrl);
    dom.detailBanner.alt = game.title;
    dom.detailIcon.src = resolveAssetUrl(game.iconUrl);
    dom.detailIcon.alt = game.title;
    dom.detailTitle.textContent = game.title;
    dom.detailSubtitle.textContent = game.subtitle || '';
    dom.detailVendor.textContent = game.vendor || 'Unknown Studio';
    if (dom.detailTopbarIcon) dom.detailTopbarIcon.src = resolveAssetUrl(game.iconUrl);
    if (dom.detailTopbarTitle) dom.detailTopbarTitle.textContent = game.title;

    const actState = getActionState(game, variant);
    dom.detailGetBtn.className = `get-btn large${actState === 'open' ? ' open' : ''}${actState === 'downloading' ? ' downloading' : ''}`;
    dom.detailGetBtn.innerHTML = actState === 'open'
      ? 'OPEN'
      : actState === 'downloading'
        ? '<span class="btn-spinner"></span><span>INSTALLING</span>'
        : `GET · ${formatBytes(variant.sizeBytes)}`;
    if (dom.detailTopbarGetBtn) {
      dom.detailTopbarGetBtn.className = `get-btn detail-topbar-get${actState === 'open' ? ' open' : ''}${actState === 'downloading' ? ' downloading' : ''}`;
      dom.detailTopbarGetBtn.innerHTML = actState === 'open'
        ? 'OPEN'
        : actState === 'downloading'
          ? '<span class="btn-spinner"></span>'
          : 'GET';
    }
    const isSymbian = isSymbianGame(game);
    const variantPickerWrap = dom.detailVariantControl.closest('.variant-picker-wrap');
    if (variantPickerWrap) {
      variantPickerWrap.classList.toggle('hidden', isSymbian && variants.length <= 1);
    }

    if (dom.detailHqBadge) {
      const isHighQuality = !isSymbian && Number(variant.sizeBytes) > 900 * 1024;
      dom.detailHqBadge.classList.toggle('hidden', !isHighQuality);
    }

    dom.detailVariantControl.innerHTML = variants.map((v, i) => {
      const label = v.orientation === 'landscape' ? `Landscape ${v.resolution.replace('x', '×')}` : `Portrait ${v.resolution.replace('x', '×')}`;
      return `<button type="button" class="seg-btn${i === state.activeVariantIndex ? ' active' : ''}" data-vidx="${i}">${label}</button>`;
    }).join('');
    dom.detailVariantControl.querySelectorAll('.seg-btn').forEach((btn) => {
      btn.addEventListener('click', () => {
        state.activeVariantIndex = Number(btn.dataset.vidx);
        renderDetailContent();
      });
    });

    const symDevice = symbianDeviceLabel(variant);
    dom.detailStats.innerHTML = `
      <div class="stat-cell">
        <div class="stat-label">${formatCount(game.ratingCount)} Ratings</div>
        <div class="stat-value">${Number(game.rating || 4.8).toFixed(1)}</div>
        <div class="stat-sub">★★★★★</div>
      </div>
      <div class="stat-cell">
        <div class="stat-label">Age</div>
        <div class="stat-value">${escapeHtml(game.ageRating || (isNsfwGame(game) ? '18+' : '9+'))}</div>
        <div class="stat-sub">Years Old</div>
      </div>
      <div class="stat-cell">
        <div class="stat-label">Category</div>
        <div class="stat-value" style="font-size:15px;padding-top:3px;">${escapeHtml(game.category || 'Game')}</div>
        <div class="stat-sub">${isSymbian ? 'Symbian S60v3' : 'J2ME Classic'}</div>
      </div>
      <div class="stat-cell">
        <div class="stat-label">Size</div>
        <div class="stat-value" style="font-size:16px;padding-top:2px;">${formatBytes(variant.sizeBytes)}</div>
        <div class="stat-sub">${isSymbian ? symDevice : escapeHtml(variant.resolution.replace('x', '×'))}</div>
      </div>
    `;

    // Linked High Res Symbian version(s) shown directly below the stats ribbon on JAR game pages
    if (dom.detailLinkedSymbianSection && dom.detailLinkedSymbianList) {
      const linkedSymbian = isSymbian
        ? []
        : visibleGames().filter((s) => isSymbianGame(s) && s.linkedJ2meId === game.id);
      dom.detailLinkedSymbianSection.classList.toggle('hidden', linkedSymbian.length === 0);
      dom.detailLinkedSymbianList.innerHTML = linkedSymbian.map((sym) => {
        const sv = preferredVariant(sym);
        const label = (sym.variants || []).length > 1 ? 'Nokia N95 / E71' : symbianDeviceLabel(sv);
        return `
        <button type="button" class="linked-symbian-card" data-open-symbian="${escapeHtml(sym.id)}">
          <img class="linked-symbian-icon" src="${escapeHtml(resolveAssetUrl(sym.iconUrl))}" alt="${escapeHtml(sym.title)}" />
          <div class="linked-symbian-meta">
            <div class="linked-symbian-name">${escapeHtml(sym.title)}</div>
            <div class="linked-symbian-sub">Symbian S60v3 · ${escapeHtml(label)}</div>
          </div>
          <span class="linked-symbian-arrow" aria-hidden="true">›</span>
        </button>
      `;
      }).join('');
      dom.detailLinkedSymbianList.querySelectorAll('[data-open-symbian]').forEach((btn) => {
        btn.addEventListener('click', () => {
          openGameDetail(btn.dataset.openSymbian);
        });
      });
    }

    const shots = (game.screenshots && game.screenshots.length) ? game.screenshots : (game.bannerUrl ? [game.bannerUrl] : []);
    dom.detailScreenshotsSection.classList.toggle('hidden', shots.length === 0);
    dom.detailScreenshots.innerHTML = shots.map((src) => (
      `<img class="screenshot-img" src="${escapeHtml(resolveAssetUrl(src))}" alt="${escapeHtml(game.title)} preview" loading="lazy" />`
    )).join('');

    dom.detailDescription.textContent = game.description || (isSymbian ? `High Res Symbian S60v3 game powered by EKA2L1 (${symDevice}).` : 'Verified J2ME MIDP-2.0 classic ready for KafeME.');
    dom.detailWhatsNewSection.classList.toggle('hidden', !game.whatsNew);
    dom.detailVersionBadge.textContent = `Version ${variant.version || '1.0'}`;
    dom.detailWhatsNew.textContent = game.whatsNew || '';

    dom.detailInfoTable.innerHTML = (isSymbian ? [
      ['Vendor', game.vendor || 'Unknown'],
      ['Category', game.category || 'Game'],
      ['Platform', `Symbian S60v3 (${symDevice})`],
      ['Resolution', `${variant.resolution.replace('x', '×')} (${variant.orientation})`],
      ['Package', variant.fileName || '—', true],
      ['Release Year', game.releaseYear || 'Classic'],
      ['Language', game.language || 'EN'],
      ['Compatibility', `EKA2L1 Engine (Headless ${symDevice.replace('Nokia ', '')})`],
      ['SHA-256', variant.sha256 ? `${variant.sha256.slice(0, 16)}…` : '—', true],
    ] : [
      ['Vendor', game.vendor || 'Unknown'],
      ['Category', game.category || 'Game'],
      ['Resolution', variant.resolution.replace('x', '×') + ` (${variant.orientation})`],
      ['MIDlet Class', variant.midletClass || '—', true],
      ['Release Year', game.releaseYear || 'Classic'],
      ['Language', game.language || 'EN'],
      ['Compatibility', 'KafeME MIDP-2.0 Engine'],
      ['SHA-256', variant.sha256 ? `${variant.sha256.slice(0, 16)}…` : '—', true],
    ]).map(([k, v, mono]) => `
      <div class="info-row">
        <span class="info-key">${escapeHtml(k)}</span>
        <span class="info-val${mono ? ' mono' : ''}">${escapeHtml(v)}</span>
      </div>
    `).join('');
  }

  /* --------------------------------------------------------------------------
     GET / Download / OPEN Action
     -------------------------------------------------------------------------- */
  function handlePrimaryAction(gameId, res) {
    const game = state.games.find((g) => g.id === gameId);
    if (!game) return;
    const variant = (game.variants || []).find((v) => v.resolution === res) || preferredVariant(game);
    if (!variant) return;

    const installed = findInstalledVariant(game, variant);
    if (installed && typeof window.KafeMEBridge?.openGame === 'function') {
      window.KafeMEBridge.openGame(String(installed.id));
      return;
    }

    const dlUrl = resolveDownloadUrl(variant.path);
    const hasBridge = typeof window.KafeMEBridge?.downloadGame === 'function';
    const isSymbian = isSymbianGame(game);

    if (hasBridge) {
      const key = variantKey(game, variant);
      if (state.downloadingKeys.has(key)) return;
      const targetRes = variant.resolution || '240x320';
      const hasRomInstalled = typeof window.KafeMEBridge?.isSymbianRomInstalledForResolution === 'function'
        ? window.KafeMEBridge.isSymbianRomInstalledForResolution(targetRes)
        : (typeof window.KafeMEBridge?.isSymbianRomInstalled === 'function'
            ? window.KafeMEBridge.isSymbianRomInstalled()
            : true);
      if (isSymbian && !hasRomInstalled) {
        // Native Android dialog will prompt for the required device ROM (N95 portrait / E71 landscape)
        try {
          window.KafeMEBridge.downloadGame(JSON.stringify({
            gameId: game.id,
            key,
            title: game.title,
            fileName: variant.fileName || `${game.id}.sisx`,
            downloadUrl: dlUrl,
            iconUrl: resolveAssetUrl(game.iconUrl),
            resolution: targetRes,
            expectedSha256: variant.sha256 || '',
            platform: 'symbian',
            vendor: game.vendor || '',
            linkedJ2meId: game.linkedJ2meId || '',
          }));
        } catch (_) {}
        return;
      }
      state.downloadingKeys.add(key);
      renderAll();
      try {
        window.KafeMEBridge.downloadGame(JSON.stringify({
          gameId: game.id,
          key,
          title: game.title,
          fileName: variant.fileName || `${game.id}.${isSymbian ? 'sisx' : 'jar'}`,
          downloadUrl: dlUrl,
          iconUrl: resolveAssetUrl(game.iconUrl),
          resolution: variant.resolution || '240x320',
          expectedSha256: variant.sha256 || '',
          platform: isSymbian ? 'symbian' : 'j2me',
          vendor: game.vendor || '',
          linkedJ2meId: game.linkedJ2meId || '',
        }));
      } catch (err) {
        state.downloadingKeys.delete(key);
        renderAll();
        showToast('Download failed to start.');
      }
    } else {
      // Standalone browser fallback: download the ROM directly
      const a = document.createElement('a');
      a.href = dlUrl;
      a.download = variant.fileName || `${game.id}.${isSymbian ? 'sisx' : 'jar'}`;
      a.target = '_blank';
      a.rel = 'noopener';
      document.body.appendChild(a);
      a.click();
      a.remove();
    }
  }

  /* --------------------------------------------------------------------------
     Search Sync & Standalone Liquid Glass Morphing Navbar
     -------------------------------------------------------------------------- */
  function setSearchQuery(query) {
    state.searchQuery = query;
    if (dom.inlineSearchInput.value !== query) dom.inlineSearchInput.value = query;
    if (dom.lgSearchInput.value !== query) dom.lgSearchInput.value = query;
    dom.inlineSearchClear.classList.toggle('hidden', query.length === 0);
    renderSearchResults();
  }

  function setLgSearchExpanded(open) {
    state.searchOpen = open;
    dom.lgNavRow.classList.toggle('search-open', open);
    if (open) {
      setTimeout(() => dom.lgSearchInput.focus(), 140);
    } else {
      dom.lgSearchInput.blur();
      setSearchQuery('');
    }
  }

  function updateDropletPosition(index) {
    if (!dom.lgDropletLens) return;
    dom.lgDropletLens.style.transform = `translateX(${index * 100}%)`;
  }

  function setStandaloneTab(tabName) {
    state.activeNavTab = tabName;
    const idx = tabName === 'home' ? 0 : tabName === 'settings' ? 1 : 2;
    document.querySelectorAll('[data-nav-tab]').forEach((btn) => {
      const isActive = btn.dataset.navTab === tabName;
      btn.classList.toggle('active', isActive);
      if (isActive) btn.setAttribute('aria-current', 'page');
      else btn.removeAttribute('aria-current');
    });
    updateDropletPosition(idx);

    if (tabName === 'settings') {
      openPrefsSheet();
    } else if (tabName === 'home') {
      if (state.activeGame) closeGameDetail();
      window.scrollTo({ top: 0, behavior: 'smooth' });
      showToast('Preview mode: Store tab is active');
    } else {
      closePrefsSheet();
      if (state.activeGame) closeGameDetail();
      else window.scrollTo({ top: 0, behavior: 'smooth' });
    }
  }

  function wireLiquidGlassScrub() {
    if (!dom.lgTabCapsule) return;
    let dragging = false;
    let startX = 0;

    dom.lgTabCapsule.addEventListener('pointerdown', (e) => {
      if (state.searchOpen) {
        setLgSearchExpanded(false);
        return;
      }
      startX = e.clientX;
      dragging = false;
      const rect = dom.lgTabCapsule.getBoundingClientRect();
      const onMove = (ev) => {
        if (!dragging && Math.abs(ev.clientX - startX) > 6) {
          dragging = true;
          dom.lgDropletLens.classList.add('dragging');
        }
        if (dragging) {
          const pad = 4;
          const slotW = (rect.width - pad * 2) / 3;
          const raw = (ev.clientX - rect.left - pad) / slotW - 0.5;
          const clamped = raw < 0 ? raw * 0.2 : raw > 2 ? 2 + (raw - 2) * 0.2 : raw;
          dom.lgDropletLens.style.transform = `translateX(${clamped * 100}%)`;
        }
      };
      const onUp = (ev) => {
        window.removeEventListener('pointermove', onMove);
        window.removeEventListener('pointerup', onUp);
        if (dragging) {
          dom.lgDropletLens.classList.remove('dragging');
          const pad = 4;
          const slotW = (rect.width - pad * 2) / 3;
          const hovered = Math.max(0, Math.min(2, Math.round((ev.clientX - rect.left - pad) / slotW - 0.5)));
          const tab = hovered === 0 ? 'home' : hovered === 1 ? 'settings' : 'store';
          setStandaloneTab(tab);
        }
      };
      window.addEventListener('pointermove', onMove);
      window.addEventListener('pointerup', onUp);
    });
  }

  /* --------------------------------------------------------------------------
     Prefs Sheet & Toast
     -------------------------------------------------------------------------- */
  function openPrefsSheet() {
    updatePrefsSegmented();
    dom.prefsBackdrop.classList.remove('hidden');
    dom.prefsBackdrop.setAttribute('aria-hidden', 'false');
  }

  function closePrefsSheet() {
    dom.prefsBackdrop.classList.add('hidden');
    dom.prefsBackdrop.setAttribute('aria-hidden', 'true');
  }

  let toastTimer = null;
  function showToast(msg) {
    dom.toast.textContent = msg;
    dom.toast.classList.remove('hidden');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => dom.toast.classList.add('hidden'), 2600);
  }

  /* --------------------------------------------------------------------------
     Event Wiring & Public API for Android WebView
     -------------------------------------------------------------------------- */
  function wireEvents() {
    window.addEventListener('scroll', () => {
      if (state.activeGame) {
        dom.detailTopbar.classList.toggle('scrolled', window.scrollY > 170);
      } else {
        dom.stickyTopbar.classList.toggle('visible', window.scrollY > 56);
      }
    }, { passive: true });

    window.addEventListener('popstate', () => {
      if (location.hash.startsWith('#game/')) {
        const gid = decodeURIComponent(location.hash.slice(6));
        openGameDetail(gid, true);
      } else if (state.activeGame) {
        closeGameDetail(true);
      }
    });

    dom.featuredTrack.addEventListener('scroll', () => {
      const track = dom.featuredTrack;
      const card = track.children[0];
      if (!card) return;
      const step = card.offsetWidth + 14;
      const idx = Math.round(track.scrollLeft / step);
      if (idx !== state.heroIndex) {
        state.heroIndex = idx;
        dom.carouselDots.querySelectorAll('.carousel-dot').forEach((d, i) => {
          d.classList.toggle('active', i === idx);
        });
      }
    }, { passive: true });

    dom.refreshBtn.addEventListener('click', loadCatalog);
    dom.retryLoadBtn.addEventListener('click', loadCatalog);
    dom.prefsBtn.addEventListener('click', openPrefsSheet);
    dom.prefsCloseBtn.addEventListener('click', closePrefsSheet);
    dom.prefsBackdrop.addEventListener('click', (e) => {
      if (e.target === dom.prefsBackdrop) closePrefsSheet();
    });

    dom.stickyStyleBtn.addEventListener('click', () => {
      applyConfig({ style: state.style === 'kafeme' ? 'liquid_glass' : 'kafeme' });
    });

    dom.styleSegmented.querySelectorAll('.seg-btn').forEach((btn) => {
      btn.addEventListener('click', () => applyConfig({ style: btn.dataset.setStyle }));
    });
    dom.themeSegmented.querySelectorAll('.seg-btn').forEach((btn) => {
      btn.addEventListener('click', () => applyConfig({ theme: btn.dataset.setTheme }));
    });

    dom.inlineSearchInput.addEventListener('input', (e) => setSearchQuery(e.target.value));
    dom.inlineSearchClear.addEventListener('click', () => {
      setSearchQuery('');
      dom.inlineSearchInput.focus();
    });

    dom.lgSearchTrigger.addEventListener('click', () => setLgSearchExpanded(true));
    dom.lgSearchInput.addEventListener('input', (e) => setSearchQuery(e.target.value));
    dom.lgSearchClose.addEventListener('click', () => {
      if (dom.lgSearchInput.value) {
        setSearchQuery('');
        dom.lgSearchInput.focus();
      } else {
        setLgSearchExpanded(false);
      }
    });

    document.querySelectorAll('[data-nav-tab]').forEach((btn) => {
      btn.addEventListener('click', () => setStandaloneTab(btn.dataset.navTab));
    });

    dom.detailBackBtn.addEventListener('click', () => closeGameDetail(false));
    document.querySelectorAll('[data-dismiss="prefs"]').forEach((el) => {
      el.addEventListener('click', closePrefsSheet);
    });
    const triggerDetailAction = () => {
      if (!state.activeGame) return;
      const v = (state.activeGame.variants || [])[state.activeVariantIndex];
      if (v) handlePrimaryAction(state.activeGame.id, v.resolution);
    };
    dom.detailGetBtn.addEventListener('click', triggerDetailAction);
    if (dom.detailTopbarGetBtn) {
      dom.detailTopbarGetBtn.addEventListener('click', triggerDetailAction);
    }

    if (state.isEmbedded && typeof window.KafeMEBridge?.openExternalUrl === 'function') {
      [dom.adminPortalLink, dom.repoLink].forEach((a) => {
        if (!a) return;
        a.addEventListener('click', (e) => {
          e.preventDefault();
          const url = a.id === 'adminPortalLink'
            ? ADMIN_PORTAL_URL
            : a.href;
          window.KafeMEBridge.openExternalUrl(url);
        });
      });
    }

    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') {
        if (state.activeGame) closeGameDetail(false);
        else if (!dom.prefsBackdrop.classList.contains('hidden')) closePrefsSheet();
        else if (state.searchOpen) setLgSearchExpanded(false);
      }
    });

    wireLiquidGlassScrub();
  }

  // Public API invoked by KafeME Android WebView via evaluateJavascript
  window.KafeMEStore = {
    applyConfig(cfg) {
      applyConfig(cfg);
    },
    setSearchQuery(query) {
      setSearchQuery(String(query || ''));
    },
    setInstalledGames(list) {
      if (Array.isArray(list)) {
        state.installedGames = list;
        renderAll();
      }
    },
    onInstallStateChanged(payload) {
      if (!payload || !payload.key) return;
      if (payload.status === 'downloading') {
        state.downloadingKeys.add(payload.key);
      } else {
        state.downloadingKeys.delete(payload.key);
        if (payload.status === 'installed') {
          refreshInstalledFromBridge();
          if (!state.isEmbedded) {
            showToast(`Installed ${payload.title || 'game'}`);
          }
        } else if (payload.status === 'error') {
          if (!state.isEmbedded) {
            showToast(payload.message || 'Install failed');
          }
        }
      }
      renderAll();
    },
    refresh() {
      loadCatalog();
    },
    handleBack() {
      if (state.activeGame && !dom.detailPage.classList.contains('hidden')) {
        closeGameDetail(false);
        return true;
      }
      if (!dom.prefsBackdrop.classList.contains('hidden')) {
        closePrefsSheet();
        return true;
      }
      if (state.searchQuery.length > 0) {
        setSearchQuery('');
        return true;
      }
      return false;
    },
  };

  document.addEventListener('DOMContentLoaded', () => {
    cacheDom();
    readInitialConfig();
    wireEvents();
    loadCatalog();
  });
})();
