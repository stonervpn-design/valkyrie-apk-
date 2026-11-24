"""
yt_fetch.py -- resolve a YouTube (or other yt-dlp-supported site) URL to a direct
audio-only stream URL + HTTP headers, for the Capture-Sound feature.

No download and no ffmpeg: we only hand the app a streamable URL, and Android's
MediaExtractor reads just the first few seconds to lift the lead melody. Returns a
JSON string so the Kotlin side can parse ok/url/headers/title/error uniformly.
"""
import json


def audio_json(page_url):
    try:
        from yt_dlp import YoutubeDL
    except Exception as e:  # dependency / import problem
        return json.dumps({"ok": False, "error": "yt-dlp unavailable: %s" % e})

    opts = {
        "quiet": True,
        "no_warnings": True,
        "skip_download": True,
        "noplaylist": True,
        # Prefer m4a/AAC audio: Android MediaExtractor decodes AAC-in-MP4 far more
        # reliably than opus-in-webm, and the m4a moov atom is at the front so a
        # partial download still decodes. Fall back to any http audio, then anything.
        "format": "bestaudio[ext=m4a][protocol^=http]/bestaudio[ext=m4a]/"
                  "bestaudio[acodec^=mp4a]/bestaudio[protocol^=http]/bestaudio/best",
    }

    def pick_from_formats(info):
        best_m4a = None
        best_any = None
        for f in info.get("formats", []) or []:
            if f.get("vcodec") not in (None, "none"):
                continue  # want audio-only
            if f.get("acodec") in (None, "none"):
                continue
            proto = f.get("protocol") or ""
            if "m3u8" in proto or "dash" in proto:
                continue  # not directly streamable by MediaExtractor
            if not f.get("url"):
                continue
            abr = f.get("abr") or f.get("tbr") or 0
            is_m4a = (f.get("ext") == "m4a") or str(f.get("acodec") or "").startswith("mp4a")
            if is_m4a and (best_m4a is None or abr > (best_m4a.get("abr") or best_m4a.get("tbr") or 0)):
                best_m4a = f
            if best_any is None or abr > (best_any.get("abr") or best_any.get("tbr") or 0):
                best_any = f
        return best_m4a or best_any

    try:
        with YoutubeDL(opts) as ydl:
            info = ydl.extract_info(page_url, download=False)
            if info is None:
                return json.dumps({"ok": False, "error": "no info extracted"})
            if "entries" in info:  # playlist -> first entry
                entries = [e for e in (info.get("entries") or []) if e]
                if not entries:
                    return json.dumps({"ok": False, "error": "empty playlist"})
                info = entries[0]

            url = info.get("url")
            headers = info.get("http_headers") or {}

            # yt-dlp sometimes returns a muxed selection instead of a top-level url
            if not url:
                reqs = info.get("requested_formats") or []
                audio_reqs = [f for f in reqs if f.get("vcodec") in (None, "none")]
                if audio_reqs:
                    url = audio_reqs[0].get("url")
                    headers = audio_reqs[0].get("http_headers") or headers

            if not url:
                best = pick_from_formats(info)
                if best:
                    url = best.get("url")
                    headers = best.get("http_headers") or headers

            if not url:
                return json.dumps({"ok": False, "error": "no streamable audio format"})

            return json.dumps(
                {
                    "ok": True,
                    "url": url,
                    "headers": headers or {},
                    "title": info.get("title") or "",
                }
            )
    except Exception as e:  # network / extractor / signature failure
        return json.dumps({"ok": False, "error": str(e)[:240]})
