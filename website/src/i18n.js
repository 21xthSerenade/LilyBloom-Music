// Shared language registry for the landing page and the wiki.
// The 22 codes match the Android app languages exactly:
// English plus ar, de, es, fr, hi, id, it, ja, ko, nl, pl, pt, ru, sv,
// th, tr, vi, zh, zh-Hant, zh-HK and zh-TW.
export const LANGUAGES = [
  { code: 'en', label: 'English' },
  { code: 'ar', label: 'العربية' },
  { code: 'de', label: 'Deutsch' },
  { code: 'es', label: 'Español' },
  { code: 'fr', label: 'Français' },
  { code: 'hi', label: 'हिन्दी' },
  { code: 'id', label: 'Indonesia' },
  { code: 'it', label: 'Italiano' },
  { code: 'ja', label: '日本語' },
  { code: 'ko', label: '한국어' },
  { code: 'nl', label: 'Nederlands' },
  { code: 'pl', label: 'Polski' },
  { code: 'pt', label: 'Português' },
  { code: 'ru', label: 'Русский' },
  { code: 'sv', label: 'Svenska' },
  { code: 'th', label: 'ไทย' },
  { code: 'tr', label: 'Türkçe' },
  { code: 'vi', label: 'Tiếng Việt' },
  { code: 'zh', label: '简体中文' },
  { code: 'zh-Hant', label: '繁體中文' },
  { code: 'zh-HK', label: '繁體中文（香港）' },
  { code: 'zh-TW', label: '繁體中文（台灣）' }
];

export const LANGUAGE_CODES = LANGUAGES.map((item) => item.code);

// Languages whose copy ships in the main bundles. Every other language is
// lazy loaded from src/locales/<code>.json so visitors only download the
// one language they read.
export const BUNDLED_LANGUAGES = ['en', 'id', 'ja'];

const localeLoaders = {
  ar: () => import('./locales/ar.json'),
  de: () => import('./locales/de.json'),
  es: () => import('./locales/es.json'),
  fr: () => import('./locales/fr.json'),
  hi: () => import('./locales/hi.json'),
  it: () => import('./locales/it.json'),
  ko: () => import('./locales/ko.json'),
  nl: () => import('./locales/nl.json'),
  pl: () => import('./locales/pl.json'),
  pt: () => import('./locales/pt.json'),
  ru: () => import('./locales/ru.json'),
  sv: () => import('./locales/sv.json'),
  th: () => import('./locales/th.json'),
  tr: () => import('./locales/tr.json'),
  vi: () => import('./locales/vi.json'),
  zh: () => import('./locales/zh.json'),
  'zh-Hant': () => import('./locales/zh-Hant.json'),
  'zh-HK': () => import('./locales/zh-HK.json'),
  'zh-TW': () => import('./locales/zh-TW.json')
};

const localeCache = new Map();

export async function loadLocale(code) {
  if (!localeLoaders[code]) return null;
  if (!localeCache.has(code)) {
    localeCache.set(code, localeLoaders[code]()
      .then((mod) => mod.default || mod)
      .catch(() => null));
  }
  return localeCache.get(code);
}

// Map one BCP 47 tag from the browser to a supported code, or null.
export function matchLanguage(tag) {
  const normalized = String(tag || '').toLowerCase().replace(/_/g, '-');
  if (!normalized) return null;
  if (normalized === 'in' || normalized.startsWith('in-')) return 'id';
  if (normalized.startsWith('zh')) {
    if (normalized.includes('hk') || normalized.includes('mo')) return 'zh-HK';
    if (normalized.includes('tw')) return 'zh-TW';
    if (normalized.includes('hant')) return 'zh-Hant';
    return 'zh';
  }
  const base = normalized.split('-')[0];
  return LANGUAGE_CODES.includes(base) ? base : null;
}

export function resolveLanguage(mode) {
  if (mode && mode !== 'auto' && LANGUAGE_CODES.includes(mode)) return mode;
  const preferred = navigator.languages?.length ? navigator.languages : [navigator.language || 'en'];
  for (const item of preferred) {
    const code = matchLanguage(item);
    if (code) return code;
  }
  return 'en';
}

export function isValidLanguageMode(mode) {
  return mode === 'auto' || LANGUAGE_CODES.includes(mode);
}

// Fill every language select with Auto plus the 22 languages, in their
// own names, so the markup only needs an empty select.
export function populateLanguageSelects() {
  document.querySelectorAll('[data-language-select]').forEach((select) => {
    const current = select.value || 'auto';
    select.innerHTML = '';
    const auto = document.createElement('option');
    auto.value = 'auto';
    auto.textContent = 'Auto';
    select.appendChild(auto);
    for (const item of LANGUAGES) {
      const option = document.createElement('option');
      option.value = item.code;
      option.textContent = item.label;
      option.lang = item.code;
      select.appendChild(option);
    }
    select.value = isValidLanguageMode(current) ? current : 'auto';
  });
}

export function applyDocumentLanguage(root, language) {
  root.dataset.language = language;
  root.lang = language;
  root.dir = language === 'ar' ? 'rtl' : 'ltr';
}

// Localized screenshot slots only exist for en, id and ja (the same English
// screenshots, per project decision). Every other language uses English.
export function screenshotLanguage(language) {
  return ['en', 'id', 'ja'].includes(language) ? language : 'en';
}
