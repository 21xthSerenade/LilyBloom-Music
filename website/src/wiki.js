import '@fontsource-variable/instrument-sans';
import '@fontsource/cormorant-garamond/latin-500.css';
import '@fontsource/cormorant-garamond/latin-600.css';
import '@fontsource/ibm-plex-mono/latin-400.css';
import '@fontsource/ibm-plex-mono/latin-500.css';
import './wiki.css';
import { CHAPTERS, DETAILS, UI } from './wikiContent.js';

const root = document.documentElement;
const systemTheme = matchMedia('(prefers-color-scheme: dark)');
let japaneseFontsPromise = null;
function loadJapaneseFonts() {
  if (!japaneseFontsPromise) {
    japaneseFontsPromise = Promise.all([
      import('@fontsource/noto-sans-jp/400.css'),
      import('@fontsource/noto-sans-jp/500.css'),
      import('@fontsource/noto-sans-jp/700.css'),
      import('@fontsource/shippori-mincho/500.css'),
      import('@fontsource/shippori-mincho/600.css')
    ]).catch(() => null);
  }
  return japaneseFontsPromise;
}


let language = root.dataset.language || 'en';
let query = '';

const esc = (s) => s.replace(/[&<>"]/g, (c) => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
const rich = (s) => esc(s).replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
const t = (obj) => (typeof obj === 'string' ? obj : (obj[language] || obj.en || ''));

function phoneFigure(ch) {
  if (!ch.img) return '';
  const cap = t(ch.cap || {});
  if (ch.localized) {
    return `<figure class="phone"><div class="phone-frame"><div class="phone-screen">
      <img class="screenshot-light" src="/showcase/${ch.localized}-${language}-light.webp" alt="${esc(cap)}" loading="lazy" decoding="async" />
      <img class="screenshot-dark" src="/showcase/${ch.localized}-${language}-dark.webp" alt="${esc(cap)}" loading="lazy" decoding="async" />
    </div></div><figcaption>${esc(cap)}</figcaption></figure>`;
  }
  return `<figure class="phone"><div class="phone-frame"><div class="phone-screen">
    <img class="screenshot-light" src="/showcase/${ch.img}-light.webp" alt="${esc(cap)}" loading="lazy" decoding="async" />
    <img class="screenshot-dark" src="/showcase/${ch.img}-dark.webp" alt="${esc(cap)}" loading="lazy" decoding="async" />
  </div></div><figcaption>${esc(cap)}</figcaption></figure>`;
}

function sectionText(sec, ch, secIndex) {
  return [t(sec.h), t(sec.b), t(DETAILS[ch?.id]?.[secIndex] || ''), ...(sec.items[language] || sec.items.en || [])].join(' ').toLowerCase();
}

function render() {
  const ui = UI[language];
  document.querySelectorAll('[data-ui]').forEach((el) => { el.textContent = ui[el.dataset.ui] || el.textContent; });
  const search = document.querySelector('[data-search]');
  search.placeholder = ui.search;
  search.setAttribute('aria-label', ui.search);
  document.title = language === 'id' ? 'Wiki · LilyBloom Music' : language === 'ja' ? 'Wiki · LilyBloom Music' : 'Wiki · LilyBloom Music';

  const tocHtml = CHAPTERS.map((ch, i) =>
    `<a href="#${ch.id}" data-toc-link="${ch.id}">${String(i + 1).padStart(2, '0')} · ${esc(t(ch.title))}</a>`).join('');
  document.querySelector('[data-toc]').innerHTML = tocHtml;
  document.querySelector('[data-toc-mobile]').innerHTML = tocHtml;

  let matchCount = 0;
  const html = CHAPTERS.map((ch, i) => {
    const sections = ch.sections.map((sec, secIndex) => {
      const visible = !query || sectionText(sec, ch, secIndex).includes(query) || t(ch.title).toLowerCase().includes(query);
      if (visible && query) matchCount += 1;
      const detail = DETAILS[ch.id]?.[secIndex];
      const items = (sec.items[language] || sec.items.en || []).map((item) => `<li>${rich(item)}</li>`).join('');
      return `<section class="wiki-section" ${visible ? '' : 'hidden'}>
        <h3>${esc(t(sec.h))}</h3>
        ${t(sec.b) ? `<p>${rich(t(sec.b))}</p>` : ''}
        ${detail ? `<p class="detail">${rich(t(detail))}</p>` : ''}
        ${items ? `<ul>${items}</ul>` : ''}
      </section>`;
    }).join('');
    const anyVisible = !query || ch.sections.some((sec, i) => sectionText(sec, ch, i).includes(query)) || t(ch.title).toLowerCase().includes(query);
    return `<section class="chapter" id="${ch.id}" ${anyVisible ? '' : 'hidden'}>
      <div class="chapter-head"><div>
        <span class="chapter-num">${String(i + 1).padStart(2, '0')}</span>
        <h2>${esc(t(ch.title))}</h2>
      </div><span class="badge badge-public">${esc(ui.badgePublic)}</span></div>
      <p class="chapter-intro">${rich(t(ch.intro))}</p>
      <div class="chapter-grid ${ch.img ? '' : 'no-phone'}">
        <div>${sections}</div>
        ${phoneFigure(ch)}
      </div>
    </section>`;
  }).join('');

  const content = document.querySelector('[data-content]');
  content.innerHTML = html + (query && matchCount === 0
    ? `<div class="no-results"><p>${esc(ui.noResults)}</p></div>` : '');
  document.querySelector('[data-search-status]').textContent = query ? ui.results(matchCount) : '';
  observeChapters();
}

let observer = null;
function observeChapters() {
  if (observer) observer.disconnect();
  observer = new IntersectionObserver((entries) => {
    entries.forEach((entry) => {
      if (entry.isIntersecting) {
        document.querySelectorAll('[data-toc-link]').forEach((a) =>
          a.classList.toggle('is-active', a.dataset.tocLink === entry.target.id));
      }
    });
  }, { rootMargin: '-20% 0px -70% 0px' });
  document.querySelectorAll('.chapter:not([hidden])').forEach((el) => observer.observe(el));
}

function resolveLanguage(mode) {
  if (mode !== 'auto') return mode;
  const preferred = navigator.languages?.length ? navigator.languages : [navigator.language || 'en'];
  for (const item of preferred) {
    const code = String(item).toLowerCase().split('-')[0];
    if (['id', 'en', 'ja'].includes(code)) return code;
  }
  return 'en';
}
function applyLanguage(mode, save = true) {
  language = resolveLanguage(mode);
  if (language === 'ja') loadJapaneseFonts();
  root.dataset.languageMode = mode;
  root.dataset.language = language;
  root.lang = language;
  document.querySelectorAll('[data-language-select]').forEach((select) => { select.value = mode; });
  if (save) { try { localStorage.setItem('lilybloom-language', mode); } catch {} }
  render();
}
function applyTheme(mode, save = true) {
  const theme = mode === 'system' ? (systemTheme.matches ? 'dark' : 'light') : mode;
  root.dataset.themeMode = mode;
  root.dataset.theme = theme;
  root.style.colorScheme = theme;
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', theme === 'dark' ? '#000000' : '#f7f7f5');
  document.querySelectorAll('[data-theme-option]').forEach((button) => {
    button.setAttribute('aria-pressed', String(button.dataset.themeOption === mode));
  });
  if (save) { try { localStorage.setItem('lilybloom-theme', mode); } catch {} }
}

applyTheme(root.dataset.themeMode || 'system', false);
applyLanguage(root.dataset.languageMode || 'auto', false);

document.querySelectorAll('[data-theme-option]').forEach((button) => {
  button.addEventListener('click', () => applyTheme(button.dataset.themeOption));
});
document.querySelectorAll('[data-language-select]').forEach((select) => {
  select.addEventListener('change', () => applyLanguage(select.value));
});
systemTheme.addEventListener('change', () => {
  if (root.dataset.themeMode === 'system') applyTheme('system', false);
});
document.querySelector('[data-search]').addEventListener('input', (event) => {
  query = event.target.value.trim().toLowerCase();
  render();
});
document.querySelector('[data-toc-mobile]').addEventListener('click', () => {
  document.querySelector('.mobile-toc').open = false;
});
