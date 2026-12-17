/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * The MPL-2.0 also grants the rights of the GNU GPL, LGPL and AGPL
 * licences under its Secondary Licences terms. Distributed as is,
 * without warranty of any kind. Cryndal Software, the Cryndal name and
 * the Cryndal logo are trademarks of Cryndal Software.
 */

package com.cryndal.browser.media

import com.cryndal.browser.core.Lang
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale

data class MediaCandidate(
    val url: String,
    val kind: String,
    val label: String,
    val sizeText: String
)

object MediaFinder {
    private val VIDEO_EXT = listOf(".mp4", ".m4v", ".webm", ".mkv", ".mov", ".avi", ".3gp", ".ts")
    private val STREAM_EXT = listOf(".m3u8", ".mpd")
    private val AUDIO_EXT = listOf(".mp3", ".m4a", ".aac", ".ogg", ".wav", ".flac", ".opus", ".weba")
    private val PHOTO_EXT = listOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif", ".bmp")
    private val FILE_EXT = listOf(".pdf", ".zip", ".apk", ".rar", ".7z")

    const val JS = """(function(){
  try {
    var out = [];
    var seen = {};
    var photoCount = 0;
    var MAX_TOTAL = 120;
    var MAX_PHOTOS = 65;
    function skip(u){
      return !u || /^blob:|^data:|^about:|^javascript:/i.test(u) || /1x1|spacer|blank\.gif|pixel\.gif|\/favicon/i.test(u);
    }
    function baseName(u){
      try {
        var x = new URL(u, location.href);
        var p = x.pathname;
        var i = p.lastIndexOf('/');
        return i >= 0 ? p.slice(i + 1) : p;
      } catch (e) { return ''; }
    }
    function extOf(u){
      try {
        var x = new URL(u, location.href);
        var p = x.pathname.toLowerCase();
        var i = p.lastIndexOf('.');
        return i >= 0 ? p.slice(i) : '';
      } catch (e) { return ''; }
    }
    var videoExts = ['.mp4','.m4v','.webm','.mkv','.mov','.avi','.3gp'];
    var streamExts = ['.m3u8','.mpd'];
    var audioExts = ['.mp3','.m4a','.aac','.ogg','.wav','.flac','.opus','.weba'];
    var photoExts = ['.jpg','.jpeg','.png','.webp','.gif','.avif','.bmp'];
    var fileExts = ['.pdf','.zip','.apk'];
    function kindFromUrl(u){
      var e = extOf(u);
      if (videoExts.indexOf(e) >= 0) return 'video';
      if (streamExts.indexOf(e) >= 0) return 'stream';
      if (audioExts.indexOf(e) >= 0) return 'audio';
      if (photoExts.indexOf(e) >= 0) return 'photo';
      if (fileExts.indexOf(e) >= 0) return 'file';
      var low = String(u || '').toLowerCase();
      if (/[?&/](mime|mime_type|type|content-type)=video(%2f|\/)/i.test(low) || /[?&](format|ext)=mp4\b/i.test(low)) return 'video';
      if (/[?&/](mime|mime_type|type|content-type)=audio(%2f|\/)/i.test(low) || /[?&](format|ext)=(mp3|m4a|aac|ogg)\b/i.test(low)) return 'audio';
      if (/[?&/](mime|mime_type|type|content-type)=image(%2f|\/)/i.test(low) || /[?&](format|fm|ext)=(jpg|jpeg|png|webp)\b/i.test(low)) return 'photo';
      return '';
    }
    function pickSrcset(ss){
      if (!ss) return '';
      var parts = String(ss).split(',');
      var best = '';
      var bestScore = -1;
      for (var i = 0; i < parts.length; i++) {
        var tok = parts[i].trim().split(/\s+/);
        if (!tok[0]) continue;
        var score = 0;
        if (tok[1]) {
          var v = parseFloat(tok[1]);
          if (isFinite(v)) score = v;
        }
        if (score >= bestScore) { bestScore = score; best = tok[0]; }
      }
      return best;
    }
    function add(u, k, l, s, baseUri){
      if (!u) return;
      try { u = new URL(String(u).trim(), baseUri || location.href).href; } catch (e) { return; }
      if (!/^https?:\/\//i.test(u) || skip(u)) return;
      if (seen[u]) return;
      if (out.length >= MAX_TOTAL) return;
      if (k === 'photo') {
        if (photoCount >= MAX_PHOTOS) return;
        photoCount++;
      }
      seen[u] = true;
      l = String(l == null ? '' : l).replace(/[\r\n\t]+/g, ' ').trim();
      if (!l) l = baseName(u);
      if (l.length > 72) l = l.slice(0, 72);
      var n = Number(s); if (!isFinite(n) || n < 0) n = 0;
      out.push({u: String(u), k: String(k), l: l, s: n});
    }
    function collectAll(root, acc){
      try {
        var els = root.querySelectorAll('*');
        for (var i = 0; i < els.length; i++) {
          acc.push(els[i]);
          if (els[i].shadowRoot) collectAll(els[i].shadowRoot, acc);
        }
      } catch (e) {}
    }
    function scanDoc(doc, baseUri){
      if (!doc) return;
      var all = [];
      collectAll(doc, all);
      for (var i = 0; i < all.length; i++) {
        var el = all[i];
        var tag = (el.tagName || '').toLowerCase();
        if (tag === 'video' || tag === 'audio') {
          var kind = tag === 'audio' ? 'audio' : 'video';
          var label = el.getAttribute('title') || el.getAttribute('aria-label') || '';
          var attrs = ['currentSrc','src'];
          for (var a = 0; a < attrs.length; a++) {
            try { if (el[attrs[a]]) add(el[attrs[a]], kind, label, 0, baseUri); } catch (e) {}
          }
          var dAttrs = ['data-src','data-video-src','data-audio-src','data-mp4','data-hls','data-url'];
          for (var a = 0; a < dAttrs.length; a++) {
            var v = el.getAttribute(dAttrs[a]);
            if (v) add(v, kind, label, 0, baseUri);
          }
          var sources = el.querySelectorAll ? el.querySelectorAll('source') : [];
          for (var j = 0; j < sources.length; j++) {
            var sUrl = sources[j].src || sources[j].getAttribute('src') || sources[j].getAttribute('data-src');
            if (sUrl) {
              var sk = kindFromUrl(sUrl) || kind;
              add(sUrl, sk === 'stream' ? 'stream' : kind, label, 0, baseUri);
            }
          }
          if (tag === 'video') {
            var poster = el.getAttribute('poster');
            if (poster) add(poster, 'photo', label || 'Video poster', 0, baseUri);
          }
        } else if (tag === 'img') {
          try {
            var nw = el.naturalWidth || 0;
            var nh = el.naturalHeight || 0;
            if (nw > 0 && nh > 0 && nw < 44 && nh < 44) continue;
            var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
            if (rect && rect.width > 0 && rect.height > 0 && rect.width < 34 && rect.height < 34) continue;
          } catch (e) {}
          var imgLabel = el.getAttribute('alt') || el.getAttribute('title') || '';
          var bestSrc = pickSrcset(el.getAttribute('data-srcset') || el.getAttribute('srcset')) ||
            el.getAttribute('data-original') ||
            el.getAttribute('data-lazy-src') ||
            el.getAttribute('data-hi-res-src') ||
            el.getAttribute('data-src') ||
            el.getAttribute('data-url') ||
            el.currentSrc ||
            el.getAttribute('src');
          if (bestSrc) add(bestSrc, 'photo', imgLabel, 0, baseUri);
        } else if (tag === 'picture') {
          var pSources = el.querySelectorAll ? el.querySelectorAll('source') : [];
          for (var j = 0; j < pSources.length; j++) {
            var pUrl = pickSrcset(pSources[j].getAttribute('data-srcset') || pSources[j].getAttribute('srcset'));
            if (pUrl) add(pUrl, 'photo', '', 0, baseUri);
          }
        } else if (tag === 'a') {
          var href = el.getAttribute('href');
          if (href) {
            var k = kindFromUrl(href);
            if (k) {
              var txt = (el.textContent || '').trim();
              add(href, k, txt || baseName(href), 0, baseUri);
            }
          }
        } else if (tag === 'meta') {
          var prop = (el.getAttribute('property') || el.getAttribute('name') || '').toLowerCase();
          var content = el.getAttribute('content') || '';
          if (content) {
            if (prop === 'og:video' || prop === 'og:video:url' || prop === 'og:video:secure_url' || prop === 'twitter:player:stream') {
              add(content, 'video', doc.title || 'Video', 0, baseUri);
            } else if (prop === 'og:audio' || prop === 'og:audio:url' || prop === 'og:audio:secure_url') {
              add(content, 'audio', doc.title || 'Audio', 0, baseUri);
            } else if (prop === 'og:image' || prop === 'og:image:secure_url' || prop === 'twitter:image' || prop === 'twitter:image:src') {
              add(content, 'photo', doc.title || 'Image', 0, baseUri);
            }
          }
        } else if (tag === 'script' && (el.getAttribute('type') || '').toLowerCase() === 'application/ld+json') {
          try {
            var raw = el.textContent || '';
            var matches = raw.match(/https?:\/\/[^"'\s<>\\]+\.(mp4|m3u8|mpd|webm|mp3|m4a|jpg|jpeg|png|webp)(\?[^"'\s<>\\]*)?/gi);
            if (matches) {
              for (var m = 0; m < matches.length && m < 12; m++) {
                var mk = kindFromUrl(matches[m]);
                if (mk) add(matches[m], mk, '', 0, baseUri);
              }
            }
          } catch (e) {}
        } else if (el.style && el.style.backgroundImage) {
          try {
            var bg = el.style.backgroundImage;
            if (bg && bg.indexOf('url(') >= 0) {
              var m = bg.match(/url\(["']?([^"')]+)["']?\)/i);
              if (m && m[1]) {
                var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
                if (!r || (r.width >= 60 && r.height >= 60)) {
                  add(m[1], 'photo', el.getAttribute('aria-label') || '', 0, baseUri);
                }
              }
            }
          } catch (e) {}
        }
      }
      try {
        var iframes = doc.querySelectorAll('iframe');
        for (var f = 0; f < iframes.length && f < 6; f++) {
          try {
            var idoc = iframes[f].contentDocument;
            if (idoc) scanDoc(idoc, iframes[f].src || baseUri);
          } catch (e) {}
        }
      } catch (e) {}
    }
    scanDoc(document, location.href);
    try {
      var globals = [];
      try { if (window.hls && window.hls.url) globals.push(window.hls.url); } catch (e) {}
      try { if (window.__hls && window.__hls.url) globals.push(window.__hls.url); } catch (e) {}
      try {
        var pl = window.player;
        if (pl) {
          if (typeof pl.source === 'string') globals.push(pl.source);
          if (pl.config && pl.config.sources) {
            for (var pi = 0; pi < pl.config.sources.length && pi < 6; pi++) {
              var ps = pl.config.sources[pi];
              if (ps && (ps.src || ps.url)) globals.push(ps.src || ps.url);
            }
          }
        }
      } catch (e) {}
      for (var gi = 0; gi < globals.length; gi++) {
        var gu = globals[gi];
        if (!gu) continue;
        var gk = kindFromUrl(gu) || 'stream';
        add(gu, gk, baseName(gu), 0, location.href);
      }
    } catch (e) {}
    try {
      var entries = performance.getEntriesByType('resource');
      var perf = [];
      for (var i = 0; i < entries.length; i++) {
        var en = entries[i];
        var name = en.name;
        if (!name || skip(name)) continue;
        var k = kindFromUrl(name);
        if (!k && (en.initiatorType === 'video' || en.initiatorType === 'audio')) k = en.initiatorType;
        if (!k) continue;
        var size = en.transferSize || en.encodedBodySize || en.decodedBodySize || 0;
        perf.push({name: name, k: k, size: size});
      }
      perf.sort(function(a, b){ return b.size - a.size; });
      for (var i = 0; i < perf.length; i++) {
        add(perf[i].name, perf[i].k, baseName(perf[i].name), perf[i].size, location.href);
      }
    } catch (e) {}
    return JSON.stringify(out);
  } catch (e) { return '[]'; }
})();"""

    fun classifyUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val clean = url.substringBefore('#')
        val lower = clean.lowercase(Locale.US)
        val path = lower.substringBefore('?')
        return when {
            STREAM_EXT.any { path.endsWith(it) } -> "stream"
            VIDEO_EXT.any { path.endsWith(it) } -> "video"
            AUDIO_EXT.any { path.endsWith(it) } -> "audio"
            PHOTO_EXT.any { path.endsWith(it) } -> "photo"
            FILE_EXT.any { path.endsWith(it) } -> "file"
            Regex("[?&/](mime|mime_type|type|content-type)=video(%2f|/)").containsMatchIn(lower) ||
                Regex("[?&](format|ext)=mp4\\b").containsMatchIn(lower) -> "video"
            Regex("[?&/](mime|mime_type|type|content-type)=audio(%2f|/)").containsMatchIn(lower) ||
                Regex("[?&](format|ext)=(mp3|m4a|aac|ogg)\\b").containsMatchIn(lower) -> "audio"
            Regex("[?&/](mime|mime_type|type|content-type)=image(%2f|/)").containsMatchIn(lower) ||
                Regex("[?&](format|fm|ext)=(jpg|jpeg|png|webp)\\b").containsMatchIn(lower) -> "photo"
            else -> null
        }
    }

    fun normalizeKind(kind: String?, url: String? = null): String {
        return when (kind?.lowercase(Locale.US).orEmpty()) {
            "video", "stream" -> if (kind.equals("stream", true)) "stream" else "video"
            "audio" -> "audio"
            "photo", "image" -> "photo"
            "file", "doc" -> "file"
            else -> classifyUrl(url) ?: "file"
        }
    }

    fun badgeFor(url: String, kind: String): String {
        val path = url.lowercase(Locale.US).substringBefore('?').substringBefore('#')
        val dot = path.lastIndexOf('.')
        if (dot >= 0) {
            val ext = path.substring(dot + 1)
            if (ext.length in 2..5 && ext.all { it.isLetterOrDigit() }) {
                return ext.uppercase(Locale.US)
            }
        }
        return when (normalizeKind(kind, url)) {
            "stream" -> "HLS"
            "video" -> "VIDEO"
            "audio" -> "AUDIO"
            "photo" -> "PHOTO"
            else -> "FILE"
        }
    }

    fun parse(jsResult: String?): List<MediaCandidate> {
        val out = mutableListOf<MediaCandidate>()
        try {
            val text = jsResult?.trim().orEmpty()
            if (text.isEmpty() || text == "null") return out
            val first = JSONTokener(text).nextValue()
            val json = when (first) {
                is String -> first
                JSONObject.NULL -> return out
                else -> text
            }
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val u = o.optString("u", "")
                val k = normalizeKind(o.optString("k", ""), u)
                val l = o.optString("l", "")
                val sz = o.optLong("s", 0L)
                if (u.length > 2000) continue
                if (!u.startsWith("http://") && !u.startsWith("https://")) continue
                out.add(MediaCandidate(u, k, l, if (sz > 0) humanSize(sz) else ""))
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return out
    }

    fun titleFor(kind: String?, label: String?): String {
        val trimmed = label?.trim().orEmpty()
        if (trimmed.isNotEmpty()) return trimmed
        return when (normalizeKind(kind)) {
            "video" -> Lang.t("ভিডিও")
            "audio" -> Lang.t("অডিও")
            "photo" -> Lang.t("ছবি")
            "stream" -> Lang.t("স্ট্রিম")
            else -> Lang.t("ফাইল")
        }
    }

    private fun humanSize(bytes: Long): String {
        if (bytes <= 0) return ""
        if (bytes < 1024) return "$bytes B"
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        if (bytes < 1024L * 1024L * 1024L) return String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
        return String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
    }
}
