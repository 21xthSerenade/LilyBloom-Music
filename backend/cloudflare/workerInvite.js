function escapeHtml(text) {
  return String(text)
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;");
}

export function invitePage({ code, origin, active, memberCount = 0, title = "", artist = "" }) {
  const deepLink = `lilybloom://party/${encodeURIComponent(code)}?server=${encodeURIComponent(origin)}`;
  const intentUri = `intent://party/${encodeURIComponent(code)}?server=${encodeURIComponent(origin)}#Intent;scheme=lilybloom;end`;
  const body = active
    ? `<div class="badge"><span class="dot"></span>Listen Together • ${memberCount} in party</div>
       <h1>Join the Music Party</h1>
       <p class="subtitle">Opening LilyBloom Music to sync playback in real time.</p>
       <div class="code-box"><div class="code-label">Party Code</div><div class="code">${escapeHtml(code)}</div>
       ${title ? `<div class="now">${escapeHtml(title)} - ${escapeHtml(artist)}</div>` : ""}</div>
       <a class="btn" href="${escapeHtml(intentUri)}">Join Party in LilyBloom Music</a>
       <p class="note">Didn't open automatically? Tap the button above.<br>
       Don't have LilyBloom Music yet? <a href="https://github.com/21xthSerenade/LilyBloom-Music/releases">Download it here</a>.</p>
       <script>setTimeout(function(){window.location.href=/Android/i.test(navigator.userAgent)?${JSON.stringify(intentUri)}:${JSON.stringify(deepLink)};},100);</script>`
    : `<div class="badge"><span class="dot offline"></span>Party Inactive</div>
       <h1>Party Not Found</h1>
       <p class="subtitle">This party code has expired or does not exist on this server.</p>
       <div class="code-box"><div class="code-label">Party Code</div><div class="code dim">${escapeHtml(code)}</div></div>
       <p class="note">Please ask the host for a new invite link.</p>`;
  return `<!DOCTYPE html><html lang="en"><head><meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>LilyBloom Music Listen Together - Party ${escapeHtml(code)}</title>
<style>*{box-sizing:border-box;margin:0;padding:0}body{background:#0b0b0e;color:#f3f3f7;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,Helvetica,Arial,sans-serif;min-height:100vh;display:flex;align-items:center;justify-content:center;padding:24px}.container{background:rgba(22,22,30,.9);border:1px solid rgba(255,255,255,.08);border-radius:28px;max-width:440px;width:100%;padding:36px 28px;text-align:center}.badge{display:inline-flex;align-items:center;gap:6px;background:rgba(255,255,255,.08);font-size:13px;font-weight:600;padding:6px 14px;border-radius:9999px;margin-bottom:20px}.dot{width:8px;height:8px;background:#00e676;border-radius:50%}.dot.offline{background:#ff5252}h1{font-size:24px;margin-bottom:8px}.subtitle{color:#9e9ea7;font-size:15px;line-height:1.5;margin-bottom:28px}.code-box{background:rgba(255,255,255,.04);border:1px solid rgba(255,255,255,.1);border-radius:18px;padding:16px 20px;margin-bottom:28px}.code-label{font-size:12px;color:#71717a;text-transform:uppercase;letter-spacing:1.5px;margin-bottom:6px}.code{font-family:ui-monospace,Menlo,monospace;font-size:32px;font-weight:800;letter-spacing:6px}.code.dim{color:#a1a1aa}.now{font-size:14px;color:#d1d1d6;margin-top:10px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.btn{display:block;width:100%;padding:16px 24px;background:#f3f3f7;color:#0b0b0e;font-size:16px;font-weight:600;text-decoration:none;border-radius:16px}.note{margin-top:24px;font-size:13px;color:#71717a;line-height:1.5}.note a{color:#f3f3f7}</style>
</head><body><div class="container">${body}</div></body></html>`;
}
