export function formatBytes(bytes, language) {
  if (!bytes) return 'APK';
  const units = ['B','KB','MB','GB'];
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) { value /= 1024; unit++; }
  return `${new Intl.NumberFormat(language === 'ja' ? 'ja-JP' : language === 'id' ? 'id-ID' : 'en-US', { maximumFractionDigits: value >= 10 ? 0 : 1 }).format(value)} ${units[unit]}`;
}
export function classifyAsset(asset) {
  const name = asset.name.toLowerCase();
  if (!name.endsWith('.apk')) return null;
  if (name.includes('arm64') || name.includes('aarch64') || name.includes('64-bit') || name.includes('64bit')) return 'arm64';
  if (name.includes('armeabi') || name.includes('arm-v7') || name.includes('armv7') || name.includes('32-bit') || name.includes('32bit')) return 'arm32';
  if (name.includes('x86_64') || name.includes('x86-64')) return 'x86';
  if (name.includes('universal')) return 'universal';
  // LilyBloom's unsuffixed public APK is the primary 64-bit build.
  if (/^lilybloom-music-v[\d.]+\.apk$/.test(name)) return 'arm64';
  return null;
}
