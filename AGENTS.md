# LyricBar agent notes

- Perception layer only (stage 1). Do NOT write the parsing layer
  (embedded tags / .lrc / online lyrics / notification-lyric consumption)
  until gate F1 concludes and a new task is issued.
- Red lines: never commit keystores, passwords, NAS/WebDAV addresses or
  credentials to this repo (README/code/docs/AGENTS); never bundle any
  Lyrico plugin files; no root/LSPosed/SystemUI hooks; do not modify
  Lyricon code — the renderer is an interface placeholder (`LyricRenderer`).
- Fixed params: package io.github.tobuusagi.lyricbar, minSdk 28,
  targetSdk 34. Signing keys are provided at packaging time, never in-repo.
- duration is always 0: never match songs or compute progress by duration
  (see SongIdentity — it has no duration field on purpose).
