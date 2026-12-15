#!/usr/bin/env python3
"""LilyTunes MCP server.

Bridges an MCP client (e.g. Muse) to the LilyTunes in-app command
endpoint (AiAssistantServer, HTTP port 8766, token-guarded) on the phone.

Config lives in phone.json next to this file (mode 600, never committed):
    {"host": "<tailscale-or-lan-ip>", "port": 8766, "token": "<pairing token>"}
Environment overrides: LILYTUNES_HOST, LILYTUNES_PORT, LILYTUNES_TOKEN.
"""
import json
import os
import re
import sys
import urllib.parse
import urllib.request

_HERE = os.path.dirname(os.path.abspath(__file__))
_cfg = {}
try:
    with open(os.path.join(_HERE, "phone.json")) as f:
        _cfg = json.load(f)
except Exception:
    pass

HOST = os.environ.get("LILYTUNES_HOST", _cfg.get("host", ""))
PORT = int(os.environ.get("LILYTUNES_PORT", _cfg.get("port", 8766)))
TOKEN = os.environ.get("LILYTUNES_TOKEN", _cfg.get("token", ""))


def command(action, params=None):
    if not HOST or not TOKEN:
        return ("LilyTunes belum dipairing. Isi phone.json (host + token dari "
                "Settings > AI Assistant di aplikasi) lalu coba lagi.")
    query = dict(params or {})
    query["token"] = TOKEN
    url = f"http://{HOST}:{PORT}/{action}?" + urllib.parse.urlencode(query)
    # Route through the egress proxy when present (Tailscale reachability).
    proxy = os.environ.get("HTTPS_PROXY", "")
    if proxy:
        proxy = proxy.rsplit(":", 1)[0] + ":3130"
        opener = urllib.request.build_opener(
            urllib.request.ProxyHandler({"http": proxy}))
    else:
        opener = urllib.request.build_opener()
    with opener.open(url, timeout=15) as resp:
        return resp.read().decode()


def search_first_video(query):
    url = "https://music.youtube.com/search?q=" + urllib.parse.quote(query)
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    html = urllib.request.urlopen(req, timeout=15).read().decode("utf-8", "ignore")
    ids = list(dict.fromkeys(re.findall(r'"videoId":"([\w-]{11})"', html)))
    return ids[0] if ids else None


TOOLS = [
    {"name": "lilytunes_play_song",
     "description": "Search a song by name and play it in LilyTunes on the phone",
     "inputSchema": {"type": "object",
                     "properties": {"query": {"type": "string"}},
                     "required": ["query"]}},
    {"name": "lilytunes_play_url",
     "description": "Play a YouTube Music song or playlist URL in LilyTunes",
     "inputSchema": {"type": "object",
                     "properties": {"url": {"type": "string"}},
                     "required": ["url"]}},
    {"name": "lilytunes_search",
     "description": "Open a search in LilyTunes and play the top result",
     "inputSchema": {"type": "object",
                     "properties": {"query": {"type": "string"}},
                     "required": ["query"]}},
    {"name": "lilytunes_pause", "description": "Pause playback",
     "inputSchema": {"type": "object", "properties": {}}},
    {"name": "lilytunes_resume", "description": "Resume playback",
     "inputSchema": {"type": "object", "properties": {}}},
    {"name": "lilytunes_next", "description": "Skip to next track",
     "inputSchema": {"type": "object", "properties": {}}},
    {"name": "lilytunes_prev", "description": "Go to previous track",
     "inputSchema": {"type": "object", "properties": {}}},
    {"name": "lilytunes_stop", "description": "Stop playback",
     "inputSchema": {"type": "object", "properties": {}}},
    {"name": "lilytunes_ping", "description": "Check the LilyTunes endpoint is reachable",
     "inputSchema": {"type": "object", "properties": {}}},
]


def call(name, args):
    if name == "lilytunes_play_song":
        video_id = search_first_video(args["query"])
        if not video_id:
            return "Lagunya tidak ketemu."
        url = f"https://music.youtube.com/watch?v={video_id}"
        return f"Memutar {args['query']}: {url}\n" + command("play", {"url": url})
    if name == "lilytunes_play_url":
        return command("play", {"url": args["url"]})
    if name == "lilytunes_search":
        return command("search", {"q": args["query"]})
    simple = {
        "lilytunes_pause": "pause",
        "lilytunes_resume": "resume",
        "lilytunes_next": "next",
        "lilytunes_prev": "prev",
        "lilytunes_stop": "stop",
        "lilytunes_ping": "ping",
    }
    if name in simple:
        return command(simple[name])
    return "unknown tool"


def main():
    for line in sys.stdin:
        try:
            msg = json.loads(line)
        except Exception:
            continue
        mid = msg.get("id")
        method = msg.get("method", "")
        if method == "initialize":
            out = {"jsonrpc": "2.0", "id": mid, "result": {
                "protocolVersion": "2024-11-05",
                "capabilities": {"tools": {}},
                "serverInfo": {"name": "lilytunes", "version": "0.1.0"}}}
        elif method == "tools/list":
            out = {"jsonrpc": "2.0", "id": mid, "result": {"tools": TOOLS}}
        elif method == "tools/call":
            params = msg.get("params", {})
            try:
                text = call(params.get("name"), params.get("arguments", {}))
            except Exception as exc:  # surface, never crash the server
                text = f"Error: {exc}"
            out = {"jsonrpc": "2.0", "id": mid,
                   "result": {"content": [{"type": "text", "text": text}]}}
        elif mid is None:
            continue
        else:
            out = {"jsonrpc": "2.0", "id": mid, "result": {}}
        print(json.dumps(out), flush=True)


if __name__ == "__main__":
    main()
