import { classifyAsset, formatBytes } from './release.js';

const root = document.documentElement;
const releaseFallback = 'https://github.com/21xthSerenade/LilyBloom-Music/releases/latest';
let releaseData = null;

/* GitHub Release downloads */
export function renderReleaseMeta() {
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
export async function loadRelease() {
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
