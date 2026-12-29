# LilyBloom Guess the Song server

Separate Cloudflare Worker for Guess the Song duels. It does not share rooms,
state, or Durable Objects with the Listen Together party server.

## Deploy

```sh
cd backend/song-guess-cloudflare
npx wrangler deploy
```

The official app build points at
`https://lilybloom-guess.21xthserenade.workers.dev` by default. Set
`SONG_GUESS_SERVER` in `local.properties` or the build environment to use a
different default.

## Self-host

Copy `wrangler.self-host.example.jsonc` to `wrangler.jsonc`, replace the public
origin with the deployed Worker URL, then deploy. In LilyBloom, open Guess the
Song, choose Duel, then Server, and enter that URL. Everyone in one room must
use the same server. Invite links and QR codes carry the server address.

`GUESS_MAX_PLAYERS=0` removes the active-player cap. The official server uses
30 active players and at most five contributed songs per player.

## Protocol

- `POST /api/rooms` creates a room.
- `POST /api/rooms/:code/join` joins a lobby.
- Authenticated room actions use `Authorization: Bearer <player token>`.
- `GET /api/rooms/:code/socket` upgrades to a hibernating WebSocket that
  broadcasts public room state.
- `GET /invite/:code` opens the app through `lilybloom://guess/:code`.

The server owns the shared pool, personal question order, choices, hints,
scores, and podium state. It never stores or streams audio; each phone loads
the snippet itself.
