import '@fontsource-variable/instrument-sans';
import '@fontsource/cormorant-garamond/latin-500.css';
import '@fontsource/cormorant-garamond/latin-500-italic.css';
import '@fontsource/cormorant-garamond/latin-600.css';
import '@fontsource/cormorant-garamond/latin-600-italic.css';
import '@fontsource/ibm-plex-mono/latin-400.css';
import '@fontsource/ibm-plex-mono/latin-500.css';
import 'lenis/dist/lenis.css';
import './styles.css';
import { translations } from './translations.js';
import { classifyAsset, formatBytes } from './release.js';

import { gsap } from 'gsap';
import { ScrollTrigger } from 'gsap/ScrollTrigger';
import Lenis from 'lenis';
import { animate, hover, press } from 'motion';

const root = document.documentElement;
const reduceMotion = matchMedia('(prefers-reduced-motion: reduce)');
const finePointer = matchMedia('(hover: hover) and (pointer: fine)');
const systemTheme = matchMedia('(prefers-color-scheme: dark)');
const releaseFallback = 'https://github.com/21xthSerenade/LilyBloom-Music/releases/latest';


const englishCopy = {};
document.querySelectorAll('[data-i18n]').forEach((el) => {
  if (!(el.dataset.i18n in englishCopy)) englishCopy[el.dataset.i18n] = el.textContent.trim();
});

let releaseData = null;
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

function resolveLanguage(mode) {
  if (mode !== 'auto') return mode;
  const preferred = navigator.languages?.length ? navigator.languages : [navigator.language || 'en'];
  for (const item of preferred) {
    const code = String(item).toLowerCase().split('-')[0];
    if (['id','en','ja'].includes(code)) return code;
  }
  return 'en';
}

function applyLanguage(mode, save = true) {
  const language = resolveLanguage(mode);
  if (language === 'ja') loadJapaneseFonts();
  root.dataset.languageMode = mode;
  root.dataset.language = language;
  root.lang = language;
  document.querySelectorAll('[data-language-select]').forEach((select) => { select.value = mode; });
  document.querySelectorAll('[data-i18n]').forEach((el) => {
    const key = el.dataset.i18n;
    el.textContent = language === 'en' ? (englishCopy[key] || el.textContent) : (translations[language]?.[key] || englishCopy[key] || el.textContent);
  });
  document.querySelectorAll('[data-localized-screen]').forEach((img) => { img.src = `/showcase/${img.dataset.localizedScreen}-${language}-${img.dataset.themeVariant}.webp`; });
  document.title = language === 'ja' ? 'LilyBloom Music · Your sound in bloom' : 'LilyBloom Music · Your sound in bloom';
  if (save) { try { localStorage.setItem('lilybloom-language', mode); } catch {} }
  renderReleaseMeta();
  requestAnimationFrame(() => ScrollTrigger.refresh());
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

/* Header + mobile menu + bottom pill */
const header = document.querySelector('[data-header]');
const menuButton = document.querySelector('[data-menu-button]');
const mobileMenu = document.querySelector('[data-mobile-menu]');
const mobilePill = document.querySelector('[data-mobile-pill]');
const hero = document.querySelector('.hero');
const downloadSection = document.querySelector('#download');
const footer = document.querySelector('.site-footer');
let pillAllowed = false;

function updateChrome() {
  header.classList.toggle('is-scrolled', scrollY > 24);
  const heroBottom = hero.getBoundingClientRect().bottom;
  const downloadRect = downloadSection.getBoundingClientRect();
  const footerRect = footer.getBoundingClientRect();
  const blocked = downloadRect.top < innerHeight * .9 || footerRect.top < innerHeight;
  pillAllowed = innerWidth <= 680 && heroBottom <= 0 && !blocked;
  mobilePill.classList.toggle('is-visible', pillAllowed);
  mobilePill.setAttribute('aria-hidden', String(!pillAllowed));
  mobilePill.inert = !pillAllowed;
}
addEventListener('scroll', updateChrome, { passive: true });
addEventListener('resize', updateChrome);
updateChrome();

menuButton.addEventListener('click', () => {
  const open = menuButton.getAttribute('aria-expanded') !== 'true';
  menuButton.setAttribute('aria-expanded', String(open));
  mobileMenu.hidden = !open;
  if (open && !reduceMotion.matches) animate(mobileMenu, { opacity: [0,1], y: [-10,0] }, { duration: .32, ease: [.22,1,.36,1] });
});
mobileMenu.querySelectorAll('a').forEach((link) => link.addEventListener('click', () => {
  menuButton.setAttribute('aria-expanded', 'false');
  mobileMenu.hidden = true;
}));

/* FAQ + other builds: Motion micro-interactions */
document.querySelectorAll('.faq-item').forEach((item) => {
  const button = item.querySelector('button');
  const answer = item.querySelector('.faq-answer');
  button.addEventListener('click', () => {
    const willOpen = button.getAttribute('aria-expanded') !== 'true';
    document.querySelectorAll('.faq-item').forEach((other) => {
      const otherButton = other.querySelector('button');
      const otherAnswer = other.querySelector('.faq-answer');
      other.classList.remove('is-open');
      otherButton.setAttribute('aria-expanded', 'false');
      if (other !== item) otherAnswer.hidden = true;
    });
    item.classList.toggle('is-open', willOpen);
    button.setAttribute('aria-expanded', String(willOpen));
    answer.hidden = !willOpen;
    if (willOpen && !reduceMotion.matches) {
      animate(answer, { opacity: [0,1], y: [-8,0] }, { duration: .38, ease: [.22,1,.36,1] });
    }
    setTimeout(() => ScrollTrigger.refresh(), 420);
  });
});

const otherToggle = document.querySelector('[data-other-toggle]');
const otherPanel = document.querySelector('[data-other-panel]');
otherToggle.addEventListener('click', () => {
  const open = otherToggle.getAttribute('aria-expanded') !== 'true';
  otherToggle.setAttribute('aria-expanded', String(open));
  otherToggle.lastElementChild.textContent = open ? '−' : '＋';
  otherPanel.hidden = !open;
  if (open && !reduceMotion.matches) animate(otherPanel, { opacity: [0,1], y: [-8,0] }, { duration: .36, ease: [.22,1,.36,1] });
  setTimeout(() => ScrollTrigger.refresh(), 400);
});

/* Showcase state */
const sceneGlows = [
  'rgba(214,119,62,.34)',
  'rgba(151,166,96,.32)',
  'rgba(125,139,79,.36)',
  'rgba(184,92,54,.34)'
];
let activeScene = 0;
let showcaseTrigger = null;
function setScene(index) {
  activeScene = Math.max(0, Math.min(3, index));
  document.querySelectorAll('[data-scene-panel]').forEach((panel) => panel.classList.toggle('is-active', Number(panel.dataset.scenePanel) === activeScene));
  document.querySelectorAll('[data-scene-screen]').forEach((screen) => screen.classList.toggle('is-active', Number(screen.dataset.sceneScreen) === activeScene));
  document.querySelectorAll('[data-scene-button]').forEach((button) => {
    const active = Number(button.dataset.sceneButton) === activeScene;
    button.classList.toggle('is-active', active);
    button.setAttribute('aria-selected', String(active));
  });
  document.querySelector('[data-showcase-glow]')?.style.setProperty('--glow', sceneGlows[activeScene]);
}
setScene(0);
document.querySelectorAll('[data-scene-button]').forEach((button) => {
  button.addEventListener('click', () => {
    const index = Number(button.dataset.sceneButton);
    if (showcaseTrigger && innerWidth >= 1101 && !reduceMotion.matches) {
      const y = showcaseTrigger.start + (showcaseTrigger.end - showcaseTrigger.start) * (index / 3);
      window.__lenis?.scrollTo(y, { duration: 1.1 }) || scrollTo({ top: y, behavior: 'smooth' });
    } else {
      setScene(index);
    }
  });
});
let touchStartX = null;
const showcaseStage = document.querySelector('[data-showcase-stage]');
showcaseStage.addEventListener('touchstart', (event) => { touchStartX = event.changedTouches[0].clientX; }, { passive: true });
showcaseStage.addEventListener('touchend', (event) => {
  if (touchStartX === null) return;
  const delta = event.changedTouches[0].clientX - touchStartX;
  if (Math.abs(delta) > 48) setScene(activeScene + (delta < 0 ? 1 : -1));
  touchStartX = null;
}, { passive: true });

/* Motion hover/press */
if (!reduceMotion.matches) {
  document.querySelectorAll('.button, .scene-controls button, .faq-item > button').forEach((el) => {
    press(el, () => {
      animate(el, { scale: .975 }, { duration: .14, ease: 'easeOut' });
      return () => animate(el, { scale: 1 }, { duration: .24, ease: [.22,1,.36,1] });
    });
  });
  if (finePointer.matches) {
    document.querySelectorAll('[data-hover-card]').forEach((card) => {
      hover(card, () => {
        animate(card, { y: -5 }, { duration: .38, ease: [.22,1,.36,1] });
        return () => animate(card, { y: 0 }, { duration: .42, ease: [.22,1,.36,1] });
      });
    });
    document.querySelectorAll('[data-float-card]').forEach((card, index) => {
      animate(card, { y: [0, index ? 9 : -9, 0] }, { duration: 5.5 + index, repeat: Infinity, ease: 'easeInOut' });
    });
  }
}

/* GSAP + Lenis */
gsap.registerPlugin(ScrollTrigger);
let lenis = null;
if (!reduceMotion.matches && finePointer.matches) {
  lenis = new Lenis({ lerp: .085, smoothWheel: true, wheelMultiplier: .92, anchors: true });
  window.__lenis = lenis;
  lenis.on('scroll', () => { ScrollTrigger.update(); updateChrome(); });
  gsap.ticker.add((time) => lenis.raf(time * 1000));
  gsap.ticker.lagSmoothing(0);
}

if (!reduceMotion.matches) {
  gsap.fromTo('.hero-title .word', { yPercent: 112, autoAlpha: 0, filter: 'blur(8px)' }, {
    yPercent: 0, autoAlpha: 1, filter: 'blur(0px)', duration: 1.05, ease: 'power4.out', stagger: .075, delay: .08
  });
  gsap.fromTo('.hero-period', { autoAlpha: 0, y: 18 }, { autoAlpha: 1, y: 0, duration: .7, ease: 'power3.out', delay: .52 });

  gsap.utils.toArray('[data-reveal]').forEach((el) => {
    if (el.closest('.hero')) {
      gsap.fromTo(el, { y: 26, autoAlpha: 0 }, { y: 0, autoAlpha: 1, duration: .9, ease: 'power3.out', delay: .18 });
      return;
    }
    gsap.fromTo(el, { y: 38, autoAlpha: 0 }, {
      y: 0, autoAlpha: 1, duration: .95, ease: 'power3.out',
      scrollTrigger: { trigger: el, start: 'top 86%', once: true }
    });
  });
  gsap.utils.toArray('[data-reveal-group]').forEach((group) => {
    gsap.fromTo(group.querySelectorAll('[data-reveal-item]'), { y: 42, autoAlpha: 0 }, {
      y: 0, autoAlpha: 1, duration: .9, ease: 'power3.out', stagger: .075,
      scrollTrigger: { trigger: group, start: 'top 84%', once: true }
    });
  });
  gsap.to('.phone-hero', {
    y: 18, ease: 'none',
    scrollTrigger: { trigger: '.hero-stage', start: 'top bottom', end: 'bottom top', scrub: 1 }
  });
  gsap.to('.hero-glow', {
    yPercent: 14, scale: 1.08, ease: 'none',
    scrollTrigger: { trigger: '.hero', start: 'top top', end: 'bottom top', scrub: 1.1 }
  });

  const mm = gsap.matchMedia();
  mm.add('(min-width: 1101px) and (hover: hover) and (pointer: fine) and (orientation: landscape)', () => {
    showcaseTrigger = ScrollTrigger.create({
      trigger: '[data-showcase-section]',
      start: 'top top',
      end: '+=1900',
      pin: true,
      anticipatePin: 1,
      scrub: .65,
      onUpdate: (self) => {
        const index = Math.min(3, Math.floor(self.progress * 4));
        if (index !== activeScene) setScene(index);
      }
    });
    return () => { showcaseTrigger?.kill(); showcaseTrigger = null; };
  });
}
addEventListener('load', () => ScrollTrigger.refresh());

/* GitHub Release downloads */
function renderReleaseMeta() {
  const language = root.dataset.language || 'en';
  const latestLabel = language === 'id' ? 'Rilis terbaru' : language === 'ja' ? '最新リリース' : 'Latest release';
  document.querySelectorAll('[data-release-version]').forEach((el) => {
    el.textContent = releaseData?.tag_name || latestLabel;
  });
  document.querySelectorAll('[data-release-date]').forEach((el) => {
    if (!releaseData?.published_at) { el.textContent = ''; return; }
    const date = new Intl.DateTimeFormat(language === 'ja' ? 'ja-JP' : language === 'id' ? 'id-ID' : 'en-US', { year: 'numeric', month: 'short', day: 'numeric' }).format(new Date(releaseData.published_at));
    el.textContent = `· ${date}`;
  });
  document.querySelectorAll('[data-total-downloads]').forEach((el) => {
    el.textContent = typeof releaseData?.totalDownloads === 'number'
      ? new Intl.NumberFormat(language === 'ja' ? 'ja-JP' : language === 'id' ? 'id-ID' : 'en-US').format(releaseData.totalDownloads)
      : '·';
  });
  document.querySelectorAll('[data-release-status]').forEach((el) => {
    if (!releaseData?.tag_name) { el.textContent = latestLabel; return; }
    const date = releaseData.published_at
      ? new Intl.DateTimeFormat(language === 'ja' ? 'ja-JP' : language === 'id' ? 'id-ID' : 'en-US', { year: 'numeric', month: 'long', day: 'numeric' }).format(new Date(releaseData.published_at))
      : '';
    const released = language === 'id' ? 'rilis' : language === 'ja' ? 'リリース' : 'released';
    el.textContent = date ? `${releaseData.tag_name}, ${released} ${date}` : releaseData.tag_name;
  });
  if (releaseData?.assetsByKind) {
    Object.entries(releaseData.assetsByKind).forEach(([kind, asset]) => {
      document.querySelectorAll(`[data-size="${kind}"]`).forEach((el) => { el.textContent = formatBytes(asset.size, language); });
    });
  }
}
async function loadRelease() {
  try {
    const response = await fetch('https://api.github.com/repos/21xthSerenade/LilyBloom-Music/releases/latest', {
      headers: { Accept: 'application/vnd.github+json' }
    });
    if (!response.ok) throw new Error(`GitHub ${response.status}`);
    const data = await response.json();
    const assetsByKind = {};
    for (const asset of data.assets || []) {
      const kind = classifyAsset(asset);
      if (kind && !assetsByKind[kind]) assetsByKind[kind] = asset;
    }
    let totalDownloads = null;
    try {
      let total = 0; let page = 1; let seen = false;
      while (page <= 10) {
        const listResponse = await fetch(`https://api.github.com/repos/21xthSerenade/LilyBloom-Music/releases?per_page=100&page=${page}`, {
          headers: { Accept: 'application/vnd.github+json' }
        });
        if (!listResponse.ok) break;
        const releases = await listResponse.json();
        if (!Array.isArray(releases) || releases.length === 0) break;
        seen = true;
        for (const release of releases) for (const asset of release.assets || []) total += asset.download_count || 0;
        if (releases.length < 100) break;
        page++;
      }
      if (seen) totalDownloads = total;
    } catch {}
    releaseData = { ...data, assetsByKind, totalDownloads };
    Object.entries(assetsByKind).forEach(([kind, asset]) => {
      document.querySelectorAll(`[data-download="${kind}"]`).forEach((link) => { link.href = asset.browser_download_url; });
    });
  } catch {
    document.querySelectorAll('[data-download]').forEach((link) => { link.href = releaseFallback; });
  } finally {
    renderReleaseMeta();
  }
}
loadRelease();

/* Gallery media: muted loop while visible, one unmuted at a time. */
const galleryVideos = [...document.querySelectorAll('video.gallery-video')];
function syncSoundButton(video) {
  const button = video.parentElement?.querySelector('[data-sound-toggle]');
  if (!button) return;
  button.textContent = video.muted ? 'Sound off' : 'Sound on';
  button.setAttribute('aria-label', video.muted ? 'Turn sound on' : 'Turn sound off');
}
document.querySelectorAll('[data-sound-toggle]').forEach((button) => {
  button.addEventListener('click', () => {
    const video = button.parentElement.querySelector('video');
    if (!video) return;
    const unmuting = video.muted;
    if (unmuting) galleryVideos.forEach((other) => { if (other !== video) { other.muted = true; syncSoundButton(other); } });
    video.muted = !unmuting;
    syncSoundButton(video);
    if (unmuting) video.play().catch(() => {});
  });
});
if (galleryVideos.length && !reduceMotion.matches && 'IntersectionObserver' in window) {
  const galleryObserver = new IntersectionObserver((entries) => {
    entries.forEach((entry) => {
      const video = entry.target;
      if (entry.isIntersecting) video.play().catch(() => {});
      else video.pause();
    });
  }, { threshold: .35 });
  galleryVideos.forEach((video) => galleryObserver.observe(video));
}
