/**
 * 官网多语言：与 App 对齐（简体中文 / 繁體香港 / 繁體台灣 / English / 日本語 / 한국어）
 * - 默认：localStorage 记忆 > 浏览器中文语言 > 简体中文（不因英文系统自动切成 English）
 * - 右上角语言切换器由本脚本注入 .nav-actions 或 body
 */
(function initSiteI18n() {
  const STORAGE_KEY = "mikcb-site-locale";
  // 与部署版本联动，避免旧 CDN/浏览器缓存缺新文案键
  // 2026-09-18：新增 hero.tails（首屏尾句轮换），改文案键必须一起改这里。
  // 2026-09-26：官网加「求 star」入口，新增 feature.open.starLink 与
  //             hero.statStarsAsk（读屏专用），nav.githubAria 净变化为零。
  // 2026-10-15：卡片链接、截图区无障碍文字与更新归档卡片接上多语言，
  //             新增 15 键（link.* / schools.actionsAria、openFullList、importWays /
  //             shots.trackAria、viewerAria、prevAria、nextAria / changelog.foot*）。
  const I18N_VERSION = "20261231-star-nav";
  const DEFAULT_LOCALE = "zh-CN";
  const SUPPORTED = [
    { id: "zh-CN", htmlLang: "zh-CN", ogLocale: "zh_CN", nativeName: "简体中文" },
    { id: "zh-HK", htmlLang: "zh-HK", ogLocale: "zh_HK", nativeName: "繁體中文（香港）" },
    { id: "zh-TW", htmlLang: "zh-TW", ogLocale: "zh_TW", nativeName: "繁體中文（台灣）" },
    { id: "en", htmlLang: "en", ogLocale: "en_US", nativeName: "English" },
    { id: "ja", htmlLang: "ja", ogLocale: "ja_JP", nativeName: "日本語" },
    { id: "ko", htmlLang: "ko", ogLocale: "ko_KR", nativeName: "한국어" },
  ];
  const SUPPORTED_IDS = SUPPORTED.map((item) => item.id);

  /** @type {Record<string, Record<string, string>>} */
  let catalogs = {};
  /** @type {string} */
  let currentLocale = DEFAULT_LOCALE;
  /** @type {Set<(locale: string) => void>} */
  const changeListeners = new Set();
  let remainingCatalogsPrefetched = false;

  function getLocaleMeta(localeId) {
    return SUPPORTED.find((item) => item.id === localeId) || SUPPORTED[0];
  }

  function normalizeBrowserTag(tag) {
    return String(tag || "")
      .trim()
      .replace(/_/g, "-");
  }

  function matchSupportedLocale(rawTag) {
    const tag = normalizeBrowserTag(rawTag);
    if (!tag) {
      return null;
    }
    const lower = tag.toLowerCase();

    if (SUPPORTED_IDS.includes(tag)) {
      return tag;
    }
    if (SUPPORTED_IDS.includes(lower)) {
      return lower;
    }

    // zh-Hans / zh-CN / zh → 简体
    if (/^zh(-hans)?(-cn)?$/i.test(lower) || lower === "zh-sg" || lower === "zh-my") {
      return "zh-CN";
    }
    // 香港
    if (/^zh(-hant)?-hk$/i.test(lower) || lower === "zh-hk") {
      return "zh-HK";
    }
    // 台湾 / 澳门等繁体
    if (
      /^zh(-hant)?(-tw)?$/i.test(lower) ||
      lower === "zh-tw" ||
      lower === "zh-mo" ||
      lower === "zh-hant"
    ) {
      return "zh-TW";
    }
    if (lower.startsWith("en")) {
      return "en";
    }
    if (lower.startsWith("ja")) {
      return "ja";
    }
    if (lower.startsWith("ko")) {
      return "ko";
    }
    return null;
  }

  /**
   * 读取 URL 上的 ?lang= / ?locale= 参数。
   *
   * 这是给搜索引擎用的：有了显式语言 URL，才能：
   *   1) 让爬虫**不执行 JS 也能**通过 hreflang 知道每种语言的地址；
   *   2) 把「语言」变成可索引、可分享、可回链的地址，而不是只存在 localStorage 里。
   * 优先于 localStorage 与浏览器语言——用户在地址栏明确指定的语言理应最高优先。
   */
  function readLocaleFromUrl() {
    try {
      const params = new URLSearchParams(window.location.search);
      const raw = params.get("lang") || params.get("locale");
      return matchSupportedLocale(raw);
    } catch {
      return null;
    }
  }

  function detectLocale() {
    const fromUrl = readLocaleFromUrl();
    if (fromUrl) {
      return fromUrl;
    }

    try {
      const stored = window.localStorage?.getItem(STORAGE_KEY);
      const fromStore = matchSupportedLocale(stored);
      if (fromStore) {
        return fromStore;
      }
    } catch {
      /* ignore */
    }

    // 浏览器语言只用于匹配中文变体；en/ja/ko 仍可用切换器手动选择
    const candidates = [];
    if (Array.isArray(navigator.languages)) {
      candidates.push(...navigator.languages);
    }
    if (navigator.language) {
      candidates.push(navigator.language);
    }
    for (const candidate of candidates) {
      const tag = matchSupportedLocale(candidate);
      if (tag && /^zh/i.test(tag)) {
        return tag;
      }
    }
    return DEFAULT_LOCALE;
  }

  /* 运行时变量：{count} 之类由调用方在 setVars 里注入，供学校数这类
     每天变的数据使用。变量值随语言切换保留，不需要各处重复传参。

     defaults 是兜底值：schools.json 拉不到时（网络不通、文件改名），
     变量没注入就会把 `{schoolCountBucket}` 原样吐到页面上。这里给每个
     已知变量一个安全默认值，保证任何情况下都读得通。 */
  const VAR_DEFAULTS = {
    schoolCount: "200",
    schoolCountShort: "200",
    schoolCountBucket: "200+",
  };

  let runtimeVars = {};

  function setVars(next) {
    runtimeVars = { ...runtimeVars, ...(next || {}) };
  }

  function getVars() {
    return { ...VAR_DEFAULTS, ...runtimeVars };
  }

  function t(key, vars) {
    const dict = catalogs[currentLocale] || catalogs[DEFAULT_LOCALE] || {};
    const fallback = catalogs[DEFAULT_LOCALE] || {};
    let text = dict[key] ?? fallback[key];
    if (text == null) {
      return null;
    }
    const merged = { ...VAR_DEFAULTS, ...runtimeVars, ...(vars || {}) };
    Object.keys(merged).forEach((name) => {
      text = text.replaceAll(`{${name}}`, String(merged[name]));
    });
    return text;
  }

  function applyAttributes(element) {
    const attrSpec = element.getAttribute("data-i18n-attr");
    if (!attrSpec) {
      return;
    }
    attrSpec.split(";").forEach((pair) => {
      const trimmed = pair.trim();
      if (!trimmed) {
        return;
      }
      const colonIndex = trimmed.indexOf(":");
      if (colonIndex <= 0) {
        return;
      }
      const attrName = trimmed.slice(0, colonIndex).trim();
      const messageKey = trimmed.slice(colonIndex + 1).trim();
      if (attrName && messageKey) {
        const value = t(messageKey);
        if (value != null && value !== "") {
          element.setAttribute(attrName, value);
        }
      }
    });
  }

  function applyElement(element) {
    const htmlKey = element.getAttribute("data-i18n-html");
    if (htmlKey) {
      const html = t(htmlKey);
      if (html != null && html !== "") {
        element.innerHTML = html;
      }
    }
    const textKey = element.getAttribute("data-i18n");
    if (textKey) {
      const text = t(textKey);
      // 缺键时保留 HTML 内置中文兜底，不要把键名写进页面
      if (text != null && text !== "") {
        element.textContent = text;
      }
    }
    const placeholderKey = element.getAttribute("data-i18n-placeholder");
    if (placeholderKey && "placeholder" in element) {
      element.placeholder = t(placeholderKey);
    }
    applyAttributes(element);
  }

  /**
   * 把 hreflang 写进 <head>：每个受支持语言一条 alternate，外加一条 x-default。
   *
   * 标准写法是这些 <link> 直接出现在静态 HTML 里；本站在生成阶段就已静态写入
   * （见各 HTML 的 <link rel="alternate" hreflang>），这里只是在语言切换后
   * 保证与当前状态一致，并为动态注入的页面兜底。
   */
  function syncHreflang() {
    const head = document.head;
    if (!head) {
      return;
    }
    // 清掉全部 hreflang（含静态写入的那些）再重建，保证每个语言只有一条，
    // 避免「静态 + 运行时」两套同时存在被读成重复声明。
    head
      .querySelectorAll('link[rel="alternate"][hreflang]')
      .forEach((node) => node.remove());

    const base = window.location.origin + window.location.pathname;
    const frag = document.createDocumentFragment();
    SUPPORTED.forEach((locale) => {
      const link = document.createElement("link");
      link.setAttribute("rel", "alternate");
      link.setAttribute("hreflang", locale.htmlLang);
      link.setAttribute("href", `${base}?lang=${locale.id}`);
      link.setAttribute("data-i18n-hreflang", "1");
      frag.appendChild(link);
    });
    const xDefault = document.createElement("link");
    xDefault.setAttribute("rel", "alternate");
    xDefault.setAttribute("hreflang", "x-default");
    xDefault.setAttribute("href", base);
    xDefault.setAttribute("data-i18n-hreflang", "1");
    frag.appendChild(xDefault);
    head.appendChild(frag);
  }

  /**
   * 把 ?lang= 同步进地址栏，并让 canonical 指向「当前语言自己」。
   *
   * 两点必须同时满足，否则 hreflang 不生效：
   *   1) hreflang 指向的地址要能打开（靠 ?lang= 参数）；
   *   2) 那个地址的 canonical 要**自指**——如果它仍然 canonical 到无参数主页，
   *      Google 会判定它们是同一页，进而忽略整组 hreflang。
   * 默认语言（zh-CN）保持 canonical 为无参数的原地址，避免自家两个地址互斗。
   */
  function syncUrl(localeId) {
    try {
      const url = new URL(window.location.href);
      if (localeId === DEFAULT_LOCALE) {
        url.searchParams.delete("lang");
        url.searchParams.delete("locale");
      } else {
        url.searchParams.set("lang", localeId);
        url.searchParams.delete("locale");
      }
      const next = url.toString();
      if (next !== window.location.href) {
        window.history.replaceState(null, "", next);
      }

      const canonical = document.querySelector('link[rel="canonical"]');
      if (canonical) {
        canonical.setAttribute("href", next);
      }
    } catch {
      /* ignore */
    }
  }

  /** 目录不可用时的页脚兜底：只把 HTML 原文里的 {year} 换成当前年份，其余文案保持原样。 */
  function applyFooterYearFromMarkup() {
    const footerCopy = document.querySelector(
      '.footer-copy[data-i18n="footer.copy"], #footer-copy'
    );
    if (footerCopy) {
      footerCopy.textContent = footerCopy.textContent.replace(
        "{year}",
        String(new Date().getFullYear())
      );
    }
  }

  function applyDocument() {
    document.documentElement.lang = getLocaleMeta(currentLocale).htmlLang;
    syncHreflang();

    const titleEl = document.querySelector("title[data-i18n]");
    if (titleEl) {
      document.title = t(titleEl.getAttribute("data-i18n"));
    }

    document
      .querySelectorAll(
        "[data-i18n], [data-i18n-html], [data-i18n-attr], [data-i18n-placeholder]"
      )
      .forEach((element) => {
        applyElement(element);
      });

    // footer.copy uses {year}
    const footerCopy = document.querySelector(
      '.footer-copy[data-i18n="footer.copy"], #footer-copy'
    );
    if (footerCopy) {
      footerCopy.textContent = t("footer.copy", {
        year: new Date().getFullYear(),
      });
    }

    const ogLocale = document.querySelector('meta[property="og:locale"]');
    if (ogLocale) {
      ogLocale.setAttribute("content", getLocaleMeta(currentLocale).ogLocale);
    }

    updateSwitcherUi();
  }

  async function setLocale(localeId, { persist = true } = {}) {
    const matched = matchSupportedLocale(localeId) || DEFAULT_LOCALE;
    try {
      await loadCatalog(matched);
      currentLocale = matched;
    } catch {
      if (!catalogs[DEFAULT_LOCALE]) {
        try {
          await loadCatalog(DEFAULT_LOCALE);
        } catch {
          return;
        }
      }
      currentLocale = DEFAULT_LOCALE;
    }
    if (persist) {
      try {
        window.localStorage?.setItem(STORAGE_KEY, currentLocale);
      } catch {
        /* ignore */
      }
      syncUrl(currentLocale);
    }
    applyDocument();
    changeListeners.forEach((listener) => {
      try {
        listener(currentLocale);
      } catch {
        /* ignore */
      }
    });
  }

  function onChange(listener) {
    if (typeof listener === "function") {
      changeListeners.add(listener);
    }
    return () => changeListeners.delete(listener);
  }

  function closeAllMenus() {
    document.querySelectorAll(".lang-switcher.is-open").forEach((root) => {
      root.classList.remove("is-open");
      const button = root.querySelector(".lang-switcher-btn");
      if (button) {
        button.setAttribute("aria-expanded", "false");
      }
    });
  }

  function updateSwitcherUi() {
    document.querySelectorAll(".lang-switcher").forEach((root) => {
      const label = root.querySelector(".lang-switcher-label");
      if (label) {
        label.textContent = getLocaleMeta(currentLocale).nativeName;
      }
      root.querySelectorAll("[data-locale-option]").forEach((option) => {
        const optionId = option.getAttribute("data-locale-option");
        const isActive = optionId === currentLocale;
        option.classList.toggle("is-active", isActive);
        option.setAttribute("aria-selected", isActive ? "true" : "false");
      });
    });
  }

  function buildSwitcherElement() {
    const root = document.createElement("div");
    root.className = "lang-switcher";

    const button = document.createElement("button");
    button.type = "button";
    button.className = "lang-switcher-btn";
    button.setAttribute("aria-haspopup", "listbox");
    button.setAttribute("aria-expanded", "false");
    button.setAttribute("data-i18n-attr", "aria-label:lang.switchAria");

    button.innerHTML =
      '<svg class="lang-switcher-icon" viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' +
      '<circle cx="12" cy="12" r="9"/>' +
      '<path d="M3 12h18"/>' +
      '<path d="M12 3a14 14 0 0 1 0 18"/>' +
      '<path d="M12 3a14 14 0 0 0 0 18"/>' +
      "</svg>" +
      '<span class="lang-switcher-label"></span>' +
      '<svg class="lang-switcher-caret" viewBox="0 0 12 12" width="10" height="10" fill="none" stroke="currentColor" stroke-width="1.8" aria-hidden="true"><path d="M2.5 4.5 6 8l3.5-3.5"/></svg>';

    const menu = document.createElement("ul");
    menu.className = "lang-switcher-menu";
    menu.setAttribute("role", "listbox");
    menu.setAttribute("data-i18n-attr", "aria-label:lang.menuAria");

    SUPPORTED.forEach((locale) => {
      const item = document.createElement("li");
      item.setAttribute("role", "option");
      item.setAttribute("data-locale-option", locale.id);
      item.lang = locale.htmlLang;
      item.tabIndex = -1;
      item.textContent = locale.nativeName;
      item.addEventListener("click", (event) => {
        event.preventDefault();
        setLocale(locale.id);
        closeAllMenus();
        button.focus({ preventScroll: true });
      });
      menu.appendChild(item);
    });

    button.addEventListener("click", () => {
      const willOpen = !root.classList.contains("is-open");
      closeAllMenus();
      if (willOpen) {
        root.classList.add("is-open");
        button.setAttribute("aria-expanded", "true");
        prefetchRemainingCatalogs();
        menu.querySelector(".is-active").focus({ preventScroll: true });
      }
    });

    menu.addEventListener("keydown", (event) => {
      if (event.key === "Escape") {
        button.focus({ preventScroll: true });
        return;
      }
      if (event.key === "Enter" || event.key === " ") {
        event.preventDefault();
        event.target.click();
        return;
      }
      if (event.key !== "ArrowDown" && event.key !== "ArrowUp") return;
      event.preventDefault();
      const next = event.key === "ArrowDown"
        ? event.target.nextElementSibling ?? menu.firstElementChild
        : event.target.previousElementSibling ?? menu.lastElementChild;
      next.focus();
    });

    root.addEventListener("focusout", (event) => {
      if (!root.contains(event.relatedTarget)) closeAllMenus();
    });

    root.appendChild(button);
    root.appendChild(menu);
    return root;
  }

  function mountSwitcher() {
    if (document.querySelector(".lang-switcher")) {
      updateSwitcherUi();
      return;
    }

    const switcher = buildSwitcherElement();
    const navActions = document.querySelector(".nav-actions");
    if (navActions) {
      const github = navActions.querySelector(".nav-github");
      if (github) {
        navActions.insertBefore(switcher, github);
      } else {
        navActions.insertBefore(switcher, navActions.firstChild);
      }
    } else {
      switcher.classList.add("lang-switcher-floating");
      document.body.appendChild(switcher);
    }
    updateSwitcherUi();
  }

  document.addEventListener("click", (event) => {
    if (!event.target.closest(".lang-switcher")) closeAllMenus();
  });

  document.addEventListener("keydown", (event) => {
    if (event.key === "Escape") {
      closeAllMenus();
    }
  });

  async function loadCatalog(localeId) {
    if (catalogs[localeId]) {
      return catalogs[localeId];
    }
    const response = await fetch(`./i18n/${localeId}.json?v=${I18N_VERSION}`, {
      cache: "force-cache",
    });
    if (!response.ok) {
      throw new Error(`i18n load failed: ${localeId} HTTP ${response.status}`);
    }
    const data = await response.json();
    catalogs[localeId] = data;
    return data;
  }

  function prefetchRemainingCatalogs() {
    if (remainingCatalogsPrefetched) {
      return;
    }
    remainingCatalogsPrefetched = true;
    SUPPORTED_IDS.forEach((localeId) => {
      if (!catalogs[localeId]) {
        void loadCatalog(localeId).catch(() => {});
      }
    });
  }

  async function bootstrap() {
    currentLocale = detectLocale();
    try {
      await loadCatalog(DEFAULT_LOCALE);
      if (currentLocale !== DEFAULT_LOCALE) {
        try {
          await loadCatalog(currentLocale);
        } catch {
          currentLocale = DEFAULT_LOCALE;
        }
      }
    } catch (error) {
      console.warn("[i18n] failed to load catalogs", error);
      // 目录拉不到（如直接以 file:// 打开、或 i18n/*.json 404）时页面会停留在 HTML 原文，
      // 页脚那句里带着 {year} 占位符，这里必须兜一手，否则用户看到的就是字面量。
      applyFooterYearFromMarkup();
      return;
    }

    // 带 ?lang= 打开时，立刻让 canonical 自指当前语言地址；
    // 否则该页仍然 canonical 到无参数版本，hreflang 会被判定为同一页而忽略。
    syncUrl(currentLocale);

    mountSwitcher();
    applyDocument();

  }

  window.I18n = {
    t,
    setVars,
    getVars,
    setLocale,
    getLocale: () => currentLocale,
    getLocales: () => SUPPORTED.slice(),
    onChange,
    apply: applyDocument,
    ready: bootstrap(),
  };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", () => {
      void window.I18n.ready;
    });
  }
})();
