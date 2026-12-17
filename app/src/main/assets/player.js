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

/* Cryndal Browser — grab the real page video into the in-page popup player.
 * - Runs in every frame (document start) when WebView supports it, and falls
 *   back to main-frame injection on older WebViews.
 * - Sees through open and closed shadow DOM, iframes and modern MSE/blob
 *   players by hooking fetch/XHR at document start to detect HLS/DASH
 *   manifests even when their URL has no .m3u8/.mpd extension.
 * - Auto-captures only a large, unmuted, actively playing video shortly after
 *   a user gesture. Tapping a video force-captures that exact video.
 * - Ads (ad networks, ad iframe hosts, ad containers) are ignored.
 */
(function () {
  try { if (location.protocol === 'file:') return; } catch (e) {}
  if (window.__bbPlayerOn) {
    try { if (window.__bbScanVideos && !window.__bbPlayerDisabled) window.__bbScanVideos(); } catch (e) {}
    return;
  }
  window.__bbPlayerOn = 1;

  var taken = 0;
  var lastHref = String(location.href || '');
  var WARM = 12000;
  var lastTap = 0;
  var lastGrabTap = 0;
  var tryState = {};
  var hookedDocs = [];
  var captured = [];
  var shadowRoots = [];

  var MEDIA_EVENTS = ['play', 'playing', 'canplay', 'loadeddata', 'loadedmetadata', 'durationchange', 'seeked', 'volumechange'];
  var AD_HOST_RE = /(^|\.)(doubleclick\.net|googlesyndication\.com|googleadservices\.com|adservice\.google\.com|imasdk\.googleapis\.com|adsrvr\.org|adnxs\.com|pubmatic\.com|rubiconproject\.com|criteo\.com|taboola\.com|outbrain\.com|mgid\.com|propellerads\.com|popads\.net|onclickads\.net|popcash\.net|adsterra\.com|hilltopads\.net|juicyads\.com|exoclick\.com|exosrv\.com|trafficjunky\.net|trafficstars\.com|bidvertiser\.com|revcontent\.com|zergnet\.com|adform\.net|smartadserver\.com|spotxchange\.com|springserve\.com|aniview\.com|connatix\.com|teads\.tv|vidoomy\.com|primis\.tech|media\.net|clickadu\.com|adcash\.com|adroll\.com|yieldmo\.com)$/i;
  var AD_PATH_RE = /(^|[\/_.?=&-])(ads?|advert(isement|ising)?|adserver|adservice|adunit|adtag|ad_tag|adslot|ad_slot|vast|vmap|vpaid|preroll|midroll|postroll|pre-roll|videoad|video-ad|banner-ad|ad_type|googleads|adsbygoogle|ad_?break)([\/_.?=&-]|$)/i;
  var AD_TOKEN_RE = /^(ads?|adsbygoogle|advert(?:isement|ising)?|ad[-_]?(?:container|wrapper|wrap|slot|unit|tag|box|banner|overlay|layer|area|space|frame|block|holder|place|zone|shelf|rail)|ads?[-_]?(?:container|wrapper|wrap|slot|unit|tag|box|banner|overlay|layer|area|space|frame|block|holder|place|zone)|(?:ad|ads|advert|advertisement)[-_]?\d+|banner[-_]?ad|video[-_]?ads?|google[-_]?ads?|dfp|gpt[-_]?ad|preroll|midroll|postroll|popunder|interstitial|sponsor(?:ed)?)$/i;
  var SKIP_EXT_RE = /\.(ts|m4s|cmfv|cmfa|m4f|m4i|vtt|srt|jpg|jpeg|png|webp|gif|js|css|html?)$/i;

  function checkHref() {
    var href = String(location.href || '');
    if (href !== lastHref) {
      lastHref = href;
      taken = 0;
    }
  }

  function isYouTubeHost() {
    return /(^|\.)(youtube\.com|youtu\.be|youtube-nocookie\.com)$/i.test(location.hostname || '');
  }

  function isYouTubeAd(v) {
    if (!v) return false;
    try {
      var cur = v;
      for (var i = 0; cur && cur.nodeType === 1 && i < 10; i++, cur = cur.parentElement) {
        var cl = classString(cur);
        if (/(^|\s)(ad-showing|ad-interrupting|ytp-ad-player-overlay|ytp-ad-module)(\s|$)/i.test(cl)) return true;
      }
      var pl = document.querySelector ? document.querySelector('.html5-video-player') : null;
      if (pl && /(^|\s)(ad-showing|ad-interrupting)(\s|$)/i.test(classString(pl))) return true;
    } catch (e) { }
    return false;
  }

  function isAdFrameHost() {
    try {
      var h = (location.hostname || '').toLowerCase();
      if (!h) return false;
      if (AD_HOST_RE.test(h)) return true;
      if (/^(ad[0-9]?|ads?|adserver|adservice|adunit|adtag|preroll|vast)[.-]/i.test(h)) return true;
    } catch (e) { }
    return false;
  }

  function direct(u) {
    if (!u) return '';
    u = String(u).trim();
    if (/^(blob|data|mediasource|filesystem|about|javascript):/i.test(u)) return '';
    try {
      u = new URL(u, location.href).href;
    } catch (e) {
      return '';
    }
    if (!/^https?:\/\//i.test(u)) return '';
    return u;
  }

  function isBlob(u) {
    return !!u && /^(blob|mediasource):/i.test(String(u).trim());
  }

  function isAdUrl(u) {
    if (!u) return false;
    var s = String(u);
    if (!/^https?:/i.test(s)) return false;
    try {
      var x = new URL(s, location.href);
      var host = (x.hostname || '').toLowerCase();
      if (host && AD_HOST_RE.test(host)) return true;
      if (/^(ad[0-9]?|ads?)[.-]/i.test(host) || /^(adserver|adservice|adunit|adtag|preroll|vast)[.-]/i.test(host)) return true;
      var pathq = (x.pathname || '') + (x.search || '');
      if (AD_PATH_RE.test(pathq)) return true;
    } catch (e) { }
    return false;
  }

  function classString(el) {
    try {
      if (!el) return '';
      if (typeof el.className === 'string') return el.className;
      if (el.getAttribute) return el.getAttribute('class') || '';
    } catch (e) { }
    return '';
  }

  function hasAdName(el) {
    try {
      var raw = (((el && el.id) || '') + ' ' + classString(el)).trim();
      if (!raw) return false;
      var parts = raw.split(/[\s_-]+/);
      for (var i = 0; i < parts.length; i++) {
        var t = String(parts[i] || '').toLowerCase();
        if (t && AD_TOKEN_RE.test(t)) return true;
      }
    } catch (e) { }
    return false;
  }

  function isAdElement(el) {
    try {
      if (!el) return false;
      if (isAdFrameHost()) return true;
      var cur = el;
      for (var i = 0; cur && cur.nodeType === 1 && i < 6; i++, cur = cur.parentElement) {
        if (cur === document.body || cur === document.documentElement) break;
        if (hasAdName(cur)) return true;
        if (cur.tagName === 'INS' && /adsbygoogle/i.test(classString(cur))) return true;
        if (cur.getAttribute) {
          if (cur.getAttribute('data-ad') !== null || cur.getAttribute('data-ad-slot') !== null) return true;
          var srcAttr = cur.getAttribute('src') || cur.getAttribute('data-src') || cur.getAttribute('data-hls') || cur.getAttribute('data-mp4') || '';
          if (srcAttr && isAdUrl(srcAttr)) return true;
        }
      }
      var v = el.tagName === 'VIDEO' ? el : (el.querySelector ? el.querySelector('video') : null);
      if (v) {
        if (v.getAttribute && (v.getAttribute('data-ad') !== null || v.getAttribute('data-ad-slot') !== null)) return true;
        var s = direct(v.currentSrc) || direct(v.src) || '';
        if (s && isAdUrl(s)) return true;
      }
    } catch (e) { }
    return false;
  }

  // ---- Stream detection (HLS/DASH manifests, progressive files) ----

  function normalizeKind(k) {
    k = String(k || '').toLowerCase();
    if (k.indexOf('hls') >= 0 || k.indexOf('m3u8') >= 0 || k.indexOf('mpegurl') >= 0) return 'hls';
    if (k.indexOf('dash') >= 0 || k.indexOf('mpd') >= 0) return 'dash';
    if (k === 'video' || k === 'file' || k === 'mp4') return 'video';
    if (k === 'audio') return 'audio';
    if (k === 'stream' || k === 'manifest') return 'stream';
    return '';
  }

  function kindFromMime(ct) {
    ct = String(ct || '').toLowerCase();
    if (!ct) return '';
    if (ct.indexOf('mpegurl') >= 0 || ct.indexOf('m3u8') >= 0) return 'hls';
    if (ct.indexOf('dash+xml') >= 0 || /(^|[\/+;\s])mpd($|;|\s)/.test(ct)) return 'dash';
    if (ct.indexOf('video/') === 0) return 'video';
    if (ct.indexOf('audio/') === 0) return 'audio';
    return '';
  }

  function kindFromUrl(u) {
    if (!u) return '';
    var low = String(u).toLowerCase();
    var path = low.split('?')[0].split('#')[0];
    if (/\.m3u8$/.test(path)) return 'hls';
    if (/\.mpd$/.test(path)) return 'dash';
    if (/[?&](?:format|type|ext|output|mime|mime_type|content-type)=(?:hls|m3u8|mpegurl)(?:&|$)/.test(low) ||
        /[?&](?:mime|mime_type|content-type)=application(?:%2f|\/)(?:x-|vnd\.apple\.)?mpegurl/.test(low)) return 'hls';
    if (/[?&](?:format|type|ext|output|mime|mime_type|content-type)=(?:dash|mpd)(?:&|$)/.test(low) ||
        /[?&](?:mime|mime_type|content-type)=application(?:%2f|\/)dash(?:%2b|\+)xml/.test(low)) return 'dash';
    if (/\.(?:mp4|m4v|webm|mkv|mov)$/.test(path)) return 'video';
    if (/[?&](?:mime|mime_type|content-type)=video(?:%2f|\/)/.test(low)) return 'video';
    if (/\.(?:mp3|m4a|aac|ogg|opus|weba)$/.test(path)) return 'audio';
    if (/[?&](?:mime|mime_type|content-type)=audio(?:%2f|\/)/.test(low)) return 'audio';
    return '';
  }

  function manifestHintUrl(u) {
    var low = String(u || '').toLowerCase();
    var path = low.split('?')[0].split('#')[0];
    if (SKIP_EXT_RE.test(path)) return '';
    if (/googlevideo\.com\/videoplayback/.test(low) && /[?&]range=/.test(low)) return '';
    var k = kindFromUrl(low);
    if (k) return k;
    if (/\/(manifest|playlists?|master)(?:[\/_.-][^\/?]*)?$/.test(path) &&
        /(hls|dash|m3u8|mpd|manifest|playlist|master|video|stream)/.test(low)) return 'stream';
    return '';
  }

  function captureStream(u, kind, mime, force) {
    if (window.__bbPlayerDisabled) return '';
    var abs = direct(u);
    if (!abs || isAdUrl(abs)) return '';
    var low = abs.toLowerCase();
    var path = low.split('?')[0].split('#')[0];
    if (SKIP_EXT_RE.test(path)) return '';
    var k = normalizeKind(kind) || kindFromUrl(abs);
    if (!k) return '';
    if ((k === 'video' || k === 'audio') && !force) {
      if (!/\.(mp4|m4v|webm|mkv|mov|mp3|m4a|aac|ogg|opus|weba)$/.test(path) &&
          !/[?&](mime|mime_type|content-type)=/.test(low)) return '';
    }
    for (var i = captured.length - 1; i >= 0; i--) {
      if (captured[i].u === abs) captured.splice(i, 1);
    }
    captured.push({ u: abs, k: k, mime: String(mime || ''), ts: Date.now() });
    while (captured.length > 24) captured.shift();
    try {
      if (window.BBPlayer && window.BBPlayer.note) {
        window.BBPlayer.note(abs, k, String(mime || ''), String(location.href || ''));
      }
    } catch (e) { }
    return k;
  }

  function inspectBodyText(raw) {
    if (!raw) return '';
    if (typeof raw === 'string') return raw.slice(0, 1024);
    try {
      var bytes = null;
      if (raw instanceof ArrayBuffer) {
        bytes = new Uint8Array(raw, 0, Math.min(raw.byteLength || 0, 1024));
      } else if (raw.buffer instanceof ArrayBuffer && typeof raw.length === 'number') {
        bytes = raw instanceof Uint8Array
          ? raw.subarray(0, Math.min(raw.length, 1024))
          : new Uint8Array(raw.buffer, raw.byteOffset || 0, Math.min(raw.length, 1024));
      }
      if (bytes) {
        var s = '';
        var n = Math.min(bytes.length, 1024);
        for (var i = 0; i < n; i++) s += String.fromCharCode(bytes[i]);
        return s;
      }
    } catch (e) { }
    return '';
  }

  function sniffCapturedBody(u, raw, ct) {
    var text = inspectBodyText(raw);
    if (!text) return false;
    text = text.replace(/^\uFEFF/, '').replace(/^\s+/, '');
    if (text.indexOf('#EXTM3U') === 0) {
      captureStream(u, 'hls', 'application/vnd.apple.mpegurl', true);
      return true;
    }
    if (/<MPD[\s>]/i.test(text)) {
      captureStream(u, 'dash', 'application/dash+xml', true);
      return true;
    }
    return false;
  }

  function bodyCouldBeManifest(url, ct) {
    var lower = String(ct || '').toLowerCase();
    if (lower && lower.indexOf('text/plain') !== 0 && lower.indexOf('octet-stream') < 0 &&
        lower.indexOf('xml') < 0) return false;
    return /(manifest|playlist|master|hls|dash|m3u8|mpd|stream|video|media|play)/i.test(String(url || ''));
  }

  function peekFetchResponse(resp, url) {
    try {
      var copy = resp.clone();
      if (!copy || !copy.body || !copy.body.getReader) return;
      var reader = copy.body.getReader();
      reader.read().then(function (r) {
        try {
          if (r && !r.done && r.value) sniffCapturedBody(url, r.value, '');
        } catch (e) { }
        try { reader.cancel(); } catch (e) { }
      }).catch(function () { });
    } catch (e) { }
  }

  function inspectXhr(xhr) {
    try {
      if (window.__bbPlayerDisabled) return;
      if (xhr.status >= 400) return;
      var u = xhr.responseURL || (xhr.__bbReqUrl ? direct(xhr.__bbReqUrl) : '');
      if (!u) return;
      var ct = '';
      try { ct = xhr.getResponseHeader('content-type') || ''; } catch (e) { }
      var k = kindFromMime(ct);
      if (!k) {
        var uk = kindFromUrl(u);
        if (uk === 'hls' || uk === 'dash') k = uk;
        else if (uk === 'video' && ct.indexOf('text/') !== 0 && ct.indexOf('json') < 0) k = uk;
      }
      if (k) {
        captureStream(u, k, ct || (k === 'hls' ? 'application/vnd.apple.mpegurl' : k === 'dash' ? 'application/dash+xml' : ''), true);
        return;
      }
      if (bodyCouldBeManifest(u, ct)) {
        var rt = '';
        try { rt = String(xhr.responseType || ''); } catch (e) { }
        if (rt === '' || rt === 'text' || rt === 'arraybuffer') {
          sniffCapturedBody(u, xhr.response, ct);
        }
      }
    } catch (e) { }
  }

  function installNetworkHooks() {
    try {
      if (window.fetch && !window.fetch.__bbNetPatched) {
        var origFetch = window.fetch;
        var patchedFetch = function (input, init) {
          if (window.__bbPlayerDisabled) return origFetch.apply(this, arguments);
          var reqUrl = '';
          try {
            reqUrl = typeof input === 'string' ? input : (input && input.url) ? input.url : String(input || '');
          } catch (e) { }
          var p = origFetch.apply(this, arguments);
          try {
            if (p && p.then) {
              p.then(function (resp) {
                try {
                  if (window.__bbPlayerDisabled) return;
                  if (resp && typeof resp.status === 'number' && resp.status >= 400) return;
                  var finalUrl = (resp && resp.url) || reqUrl;
                  var ct = '';
                  try {
                    ct = resp && resp.headers && resp.headers.get ? (resp.headers.get('content-type') || '') : '';
                  } catch (e) { }
                  var k = kindFromMime(ct);
                  if (!k) {
                    var uk = kindFromUrl(finalUrl) || kindFromUrl(reqUrl);
                    if (uk === 'hls' || uk === 'dash') k = uk;
                    else if (uk === 'video' && ct.indexOf('text/') !== 0 && ct.indexOf('json') < 0) k = uk;
                  }
                  if (k) {
                    captureStream(finalUrl, k, ct || (k === 'hls' ? 'application/vnd.apple.mpegurl' : k === 'dash' ? 'application/dash+xml' : ''), true);
                  } else if (resp && resp.clone && bodyCouldBeManifest(finalUrl, ct)) {
                    peekFetchResponse(resp, finalUrl);
                  }
                } catch (e) { }
              }).catch(function () { });
            }
          } catch (e) { }
          return p;
        };
        patchedFetch.__bbNetPatched = true;
        window.fetch = patchedFetch;
      }
    } catch (e) { }
    try {
      if (window.XMLHttpRequest && XMLHttpRequest.prototype && !XMLHttpRequest.prototype.open.__bbNetPatched) {
        var origOpen = XMLHttpRequest.prototype.open;
        var origSend = XMLHttpRequest.prototype.send;
        var patchedOpen = function (method, url) {
          try { this.__bbReqUrl = String(url || ''); } catch (e) { }
          return origOpen.apply(this, arguments);
        };
        var patchedSend = function () {
          if (window.__bbPlayerDisabled) return origSend.apply(this, arguments);
          var xhr = this;
          try {
            if (!xhr.__bbXhrHooked) {
              xhr.__bbXhrHooked = 1;
              xhr.addEventListener('load', function () { inspectXhr(xhr); });
            }
          } catch (e) { }
          return origSend.apply(this, arguments);
        };
        patchedOpen.__bbNetPatched = true;
        patchedSend.__bbNetPatched = true;
        XMLHttpRequest.prototype.open = patchedOpen;
        XMLHttpRequest.prototype.send = patchedSend;
      }
    } catch (e) { }
  }

  function globalMediaUrls() {
    var out = [];
    function pushRaw(u) {
      var d = direct(u);
      if (d && !isAdUrl(d)) out.push(d);
    }
    try { if (window.hls && window.hls.url) pushRaw(window.hls.url); } catch (e) { }
    try { if (window.__hls && window.__hls.url) pushRaw(window.__hls.url); } catch (e) { }
    try {
      var p = window.player;
      if (p) {
        if (typeof p.source === 'string') pushRaw(p.source);
        if (p.media && p.media.currentSrc) pushRaw(p.media.currentSrc);
        if (p.config && p.config.sources) {
          var srcs = p.config.sources;
          for (var i = 0; i < srcs.length && i < 6; i++) pushRaw(srcs[i].src || srcs[i].url || '');
        }
      }
    } catch (e) { }
    try {
      var vj = window.videojs && typeof window.videojs.getPlayers === 'function' ? window.videojs.getPlayers() : null;
      if (vj) {
        for (var k in vj) {
          if (!Object.prototype.hasOwnProperty.call(vj, k)) continue;
          var pl = vj[k];
          if (!pl) continue;
          if (typeof pl.currentSrc === 'function') pushRaw(pl.currentSrc());
          if (typeof pl.src === 'function') { try { pushRaw(pl.src()); } catch (e) { } }
          try {
            if (pl.tech_ && pl.tech_.hls && pl.tech_.hls.url) pushRaw(pl.tech_.hls.url);
          } catch (e) { }
        }
      }
    } catch (e) { }
    return out;
  }

  function perfMediaUrl() {
    try {
      for (var c = captured.length - 1; c >= 0; c--) {
        var cap = captured[c];
        if (!cap || !cap.u || isAdUrl(cap.u)) continue;
        if (cap.k === 'hls' || cap.k === 'dash') return cap.u;
      }
      var globals = globalMediaUrls();
      for (var g = 0; g < globals.length; g++) {
        var gu = globals[g];
        var gk = manifestHintUrl(gu);
        if (gk === 'hls' || gk === 'dash') return gu;
      }
      for (var c2 = captured.length - 1; c2 >= 0; c2--) {
        var cap2 = captured[c2];
        if (cap2 && cap2.u && cap2.k === 'stream' && !isAdUrl(cap2.u)) return cap2.u;
      }
      var entries = performance.getEntriesByType('resource');
      var bestStream = '';
      var fallback = '';
      for (var i = entries.length - 1; i >= 0; i--) {
        var name = entries[i] && entries[i].name;
        if (!name) continue;
        var u = direct(name);
        if (!u || isAdUrl(u)) continue;
        var low = u.toLowerCase();
        var path = low.split('?')[0].split('#')[0];
        if (SKIP_EXT_RE.test(path)) continue;
        if (/googlevideo\.com\/videoplayback/i.test(low) && /[?&]range=/i.test(low)) continue;
        var k = manifestHintUrl(u);
        if (k === 'hls' || k === 'dash') {
          if (!bestStream) bestStream = u;
          if (/master|playlist|manifest|index/i.test(path)) return u;
          continue;
        }
        if (k === 'stream') {
          if (!bestStream) bestStream = u;
          continue;
        }
        if (!fallback && (k === 'video' || entries[i].initiatorType === 'video')) {
          fallback = u;
        }
      }
      if (bestStream) return bestStream;
      for (var c3 = captured.length - 1; c3 >= 0; c3--) {
        var cap3 = captured[c3];
        if (cap3 && cap3.u && cap3.k === 'video' && !isAdUrl(cap3.u)) return cap3.u;
      }
      for (var g2 = 0; g2 < globals.length; g2++) {
        var gu2 = globals[g2];
        if (manifestHintUrl(gu2) === 'video') return gu2;
      }
      return fallback;
    } catch (e) {
      return '';
    }
  }

  // ---- DOM traversal that pierces open + closed shadow DOM ----

  function patchShadow() {
    try {
      var proto = window.Element && Element.prototype;
      if (!proto || !proto.attachShadow) return;
      var orig = proto.attachShadow;
      if (orig.__bbPatched) return;
      var patched = function (init) {
        var root = orig.apply(this, arguments);
        try {
          if (root) {
            if (shadowRoots.indexOf(root) < 0) {
              shadowRoots.push(root);
              if (shadowRoots.length > 240) shadowRoots.shift();
            }
            hookMediaRoot(root);
            watchDom(root);
          }
        } catch (e) { }
        return root;
      };
      patched.__bbPatched = true;
      proto.attachShadow = patched;
    } catch (e) { }
  }

  function deepCollect(root, selector, out, visited, limit, counter) {
    if (!root || out.length >= limit || counter.n > 14000) return;
    if (visited.indexOf(root) >= 0) return;
    visited.push(root);
    try {
      var found = root.querySelectorAll ? root.querySelectorAll(selector) : [];
      for (var i = 0; i < found.length && out.length < limit; i++) {
        if (out.indexOf(found[i]) < 0) out.push(found[i]);
      }
    } catch (e) { }
    try {
      var nodes = root.querySelectorAll ? root.querySelectorAll('*') : [];
      var max = Math.min(nodes.length, 4000);
      counter.n += max;
      for (var j = 0; j < max && out.length < limit && counter.n <= 14000; j++) {
        var el = nodes[j];
        var sr = null;
        try { sr = el.shadowRoot; } catch (e) { }
        if (sr) deepCollect(sr, selector, out, visited, limit, counter);
      }
    } catch (e) { }
  }

  function deepQuery(selector, root) {
    var out = [];
    var visited = [];
    var counter = { n: 0 };
    var r = root || document;
    deepCollect(r, selector, out, visited, 160, counter);
    for (var i = 0; i < shadowRoots.length && out.length < 200 && counter.n <= 14000; i++) {
      var sr = shadowRoots[i];
      if (!sr || visited.indexOf(sr) >= 0) continue;
      try {
        if (r === document || r.nodeType === 9) {
          deepCollect(sr, selector, out, visited, 200, counter);
        } else if (r && r.nodeType === 1) {
          var h = sr.host;
          if (h && (h === r || (r.contains && r.contains(h)))) {
            deepCollect(sr, selector, out, visited, 200, counter);
          }
        }
      } catch (e) { }
    }
    return out;
  }

  function localVideos() {
    return deepQuery('video', document);
  }

  function pickBestVideoIn(root) {
    var vids = deepQuery('video', root);
    var best = null;
    var bestScore = -1;
    for (var i = 0; i < vids.length; i++) {
      var v = vids[i];
      var area = 0;
      try {
        var r = v.getBoundingClientRect ? v.getBoundingClientRect() : null;
        area = r ? Math.max(0, r.width) * Math.max(0, r.height) : 0;
      } catch (e) { }
      var score = area;
      try {
        if (!v.paused) score += 1e12;
        if (!v.muted && v.volume > 0) score += 1e9;
      } catch (e) { }
      if (score > bestScore) {
        bestScore = score;
        best = v;
      }
    }
    return best;
  }

  function pickSrc(v) {
    if (!v) return '';
    var attrs = ['currentSrc', 'src'];
    for (var i = 0; i < attrs.length; i++) {
      var s = direct(v[attrs[i]]);
      if (s) return s;
    }
    var dAttrs = ['data-hls', 'data-mp4', 'data-video-src', 'data-src', 'data-url', 'data-video', 'data-stream'];
    for (var j = 0; j < dAttrs.length; j++) {
      var ds = direct(v.getAttribute && v.getAttribute(dAttrs[j]));
      if (ds) return ds;
    }
    var ss = v.querySelectorAll ? v.querySelectorAll('source') : [];
    for (var k = 0; k < ss.length; k++) {
      var x = direct(ss[k].src || (ss[k].getAttribute && (ss[k].getAttribute('src') || ss[k].getAttribute('data-src'))));
      if (x) return x;
    }
    return '';
  }

  function isLargePlayer(v) {
    try {
      var r = v.getBoundingClientRect ? v.getBoundingClientRect() : null;
      if (!r) return false;
      var vw = window.innerWidth || 360;
      var minW = Math.min(260, Math.max(180, vw * 0.48));
      return r.width >= minW && r.height >= 100;
    } catch (e) {
      return false;
    }
  }

  // ---- Capture logic ----

  function tryTubeFrom(v, force) {
    try {
      if (!v || window.__bbPlayerDisabled) return false;
      if (isYouTubeAd(v)) return false;
      var now = Date.now();
      if (v.__bbLastOpen && now - v.__bbLastOpen < 1200) return false;
      if (!force) {
        if (v.muted || v.volume === 0) return false;
        if (v.paused || !isLargePlayer(v)) return false;
        if (now - lastTap > WARM) return false;
      }
      if (!window.BBPlayer || !window.BBPlayer.openTube) return false;
      v.__bbLastOpen = now;
      var ok = !!window.BBPlayer.openTube(String(location.href || ''), document.title || '');
      if (ok) {
        try { v.pause(); } catch (e) { }
      } else {
        v.__bbLastOpen = 0;
      }
      return ok;
    } catch (e) {
      return false;
    }
  }

  function take(v, force) {
    checkHref();
    if (window.__bbPlayerDisabled || !v) return false;
    if (!window.BBPlayer || !window.BBPlayer.open) return false;
    if (isYouTubeHost()) return tryTubeFrom(v, force);
    if (isAdElement(v)) return false;

    var now = Date.now();
    var cooldown = force ? 700 : 2500;
    if (v.__bbLastOpen && now - v.__bbLastOpen < cooldown) return false;

    var r = null;
    try { r = v.getBoundingClientRect ? v.getBoundingClientRect() : null; } catch (e) { }
    var largePlaying = !v.paused && isLargePlayer(v);
    if (!force) {
      if (taken >= 20) return false;
      if (v.muted || v.volume === 0) return false;
      var d = v.duration;
      if (isFinite(d) && d > 0 && d < 3) return false;
      if (r && r.width > 0 && r.height > 0 && (r.width < 90 || r.height < 54)) return false;
      if (!largePlaying) return false;
      if (now - lastTap > WARM) return false;
    }

    var rawSrc = pickSrc(v);
    var blob = isBlob(v.currentSrc) || isBlob(v.src) ||
      isBlob(v.getAttribute && v.getAttribute('src')) || !!v.srcObject;
    var perf = perfMediaUrl();
    var payload = '';
    if (blob) {
      // hls.js / dash.js / MSE: JS-captured manifest first, native sniffed stream as fallback.
      payload = 'blob:' + (perf && !isAdUrl(perf) ? perf : '');
    } else if (rawSrc) {
      if (isAdUrl(rawSrc)) return false;
      payload = rawSrc;
    } else if (force) {
      payload = perf && !isAdUrl(perf) ? 'blob:' + perf : 'blob:';
    }
    if (!payload) return false;

    v.__bbLastOpen = now;
    var ok = false;
    try {
      ok = !!window.BBPlayer.open(payload, document.title || '', String(location.href || ''));
    } catch (e) {
      ok = false;
    }
    if (ok) {
      try { v.pause(); } catch (e) { }
      if (!force) taken++;
      if (force) {
        try {
          if (document.fullscreenElement && document.exitFullscreen) {
            document.exitFullscreen();
          } else if (document.webkitFullscreenElement && document.webkitExitFullscreen) {
            document.webkitExitFullscreen();
          }
        } catch (e) { }
      }
    } else {
      v.__bbLastOpen = 0;
    }
    return ok;
  }

  function scheduleRetry(v, force) {
    if (window.__bbPlayerDisabled || !v || !v.isConnected) return;
    var st = tryState[v.__bbId];
    if (!st || st.timer) return;
    var delays = [150, 450, 900, 1500, 2400, 3600, 5000, 7000];
    if (st.n >= delays.length) return;
    var wait = delays[st.n++];
    st.timer = setTimeout(function () {
      st.timer = null;
      if (window.__bbPlayerDisabled || !v.isConnected) return;
      if (!force && Date.now() - lastTap > WARM) return;
      tryTake(v, !!force, true);
    }, wait);
  }

  function tryTake(v, force, isRetry) {
    if (window.__bbPlayerDisabled || !v || !v.isConnected) return false;
    if (!v.__bbId) v.__bbId = String(Math.random()).slice(2);
    var now = Date.now();
    var st = tryState[v.__bbId];
    if (!st) st = tryState[v.__bbId] = { n: 0, timer: null, lastTry: 0 };
    if (!isRetry) {
      if (force) {
        if (st.timer) { clearTimeout(st.timer); st.timer = null; }
        st.n = 0;
      } else {
        if (now - st.lastTry < 300) {
          scheduleRetry(v, false);
          return false;
        }
        if (now - lastTap > WARM) return false;
      }
    }
    st.lastTry = now;
    if (take(v, !!force)) {
      if (st.timer) { clearTimeout(st.timer); st.timer = null; }
      st.n = 0;
      return true;
    }
    scheduleRetry(v, !!force);
    return false;
  }

  function onVideo(v, force) {
    if (!v || v.tagName !== 'VIDEO') return;
    tryTake(v, !!force, false);
  }

  function markTap() {
    lastTap = Date.now();
  }

  function videoAtPoint(x, y) {
    if (typeof x !== 'number' || typeof y !== 'number') return null;
    var vids = localVideos();
    var best = null;
    var bestScore = -1;
    for (var i = 0; i < vids.length; i++) {
      var v = vids[i];
      var r = null;
      try { r = v.getBoundingClientRect ? v.getBoundingClientRect() : null; } catch (e) { }
      if (!r || r.width < 24 || r.height < 24) continue;
      if (x < r.left - 2 || x > r.right + 2 || y < r.top - 2 || y > r.bottom + 2) continue;
      var score = r.width * r.height;
      try {
        if (!v.paused) score += 1e12;
        if (!v.muted && v.volume > 0) score += 1e9;
      } catch (e) { }
      if (score > bestScore) {
        bestScore = score;
        best = v;
      }
    }
    if (best) return best;
    try {
      var el = document.elementFromPoint ? document.elementFromPoint(x, y) : null;
      for (var d = 0; el && d < 8; d++) {
        if (el.tagName === 'VIDEO') return el;
        var root = el.getRootNode ? el.getRootNode() : null;
        el = el.parentElement || (root && root.host) || null;
      }
    } catch (e) { }
    return null;
  }

  function shouldSkipTap(e, v) {
    try {
      var path = e && e.composedPath ? e.composedPath() : null;
      var t = (path && path.length) ? path[0] : (e && e.target);
      if (!t || t.nodeType !== 1 || !t.closest) return false;
      if (t.closest('input,select,textarea,option,[role="slider"],[role="menuitem"]')) return true;
      var ctrl = t.closest('button,[role="button"],a[href]');
      if (ctrl && v) {
        var cr = ctrl.getBoundingClientRect ? ctrl.getBoundingClientRect() : null;
        var vr = v.getBoundingClientRect ? v.getBoundingClientRect() : null;
        if (cr && vr && vr.width > 0 && vr.height > 0) {
          var ca = cr.width * cr.height;
          var va = vr.width * vr.height;
          // Small overlay buttons (mute/settings/share) and small links keep their
          // normal behaviour; a large button/link covering the video is treated as
          // tapping the video itself.
          if (ca < va * 0.22) return true;
        }
      }
    } catch (err) { }
    return false;
  }

  function swallowTap(e) {
    try { if (e.cancelable) e.preventDefault(); } catch (err) { }
    try { e.stopPropagation(); } catch (err) { }
    try { if (e.stopImmediatePropagation) e.stopImmediatePropagation(); } catch (err) { }
  }

  function handleTapGrab(e) {
    if (window.__bbPlayerDisabled) return false;
    var now = Date.now();
    if (now - lastGrabTap < 350) return false;
    var x = null, y = null;
    if (e.changedTouches && e.changedTouches.length) {
      x = e.changedTouches[0].clientX;
      y = e.changedTouches[0].clientY;
    } else if (typeof e.clientX === 'number') {
      x = e.clientX;
      y = e.clientY;
    }
    if (x === null || y === null) return false;
    markTap();
    var v = videoAtPoint(x, y);
    if (!v || isAdElement(v) || shouldSkipTap(e, v)) return false;
    lastGrabTap = now;
    var grabbed = false;
    if (isYouTubeHost()) {
      grabbed = tryTubeFrom(v, true);
    } else {
      if (!v.__bbId) v.__bbId = String(Math.random()).slice(2);
      var st = tryState[v.__bbId];
      if (st && st.timer) { clearTimeout(st.timer); st.timer = null; }
      if (st) st.n = 0;
      grabbed = tryTake(v, true, false);
    }
    if (grabbed) swallowTap(e);
    return grabbed;
  }

  function findYouTubeFrame() {
    try {
      var frames = deepQuery('iframe');
      for (var i = 0; i < frames.length && i < 24; i++) {
        var f = frames[i];
        var u = f.src || f.getAttribute('src') || f.getAttribute('data-src') || '';
        if (!u) continue;
        var abs = direct(u);
        if (!abs) continue;
        if (/^https?:\/\/(www\.|m\.)?(youtube\.com|youtube-nocookie\.com)\/embed\/|^https?:\/\/youtu\.be\//i.test(abs)) {
          return { url: abs, title: f.getAttribute('title') || f.getAttribute('aria-label') || '' };
        }
      }
    } catch (e) { }
    return null;
  }

  // ---- DOM observers / media listeners ----

  function hookMediaRoot(root) {
    try {
      if (!root || root.__bbMediaHooked) return;
      root.__bbMediaHooked = 1;
      for (var i = 0; i < MEDIA_EVENTS.length; i++) {
        root.addEventListener(MEDIA_EVENTS[i], onMediaEvent, true);
      }
    } catch (e) { }
  }

  function onMediaEvent(e) {
    if (window.__bbPlayerDisabled) return;
    var v = e && e.target;
    if (!v || v.tagName !== 'VIDEO') return;
    if (e.type === 'volumechange') {
      if (!v.paused && !v.muted && v.volume > 0) onVideo(v, false);
      return;
    }
    if (e.type === 'loadedmetadata') {
      if (!v.paused) onVideo(v, false);
      return;
    }
    if (!v.paused) onVideo(v, false);
  }

  function hookIframesIn(root) {
    try {
      var frames = deepQuery('iframe', root);
      for (var i = 0; i < frames.length && i < 18; i++) {
        try {
          if (frames[i].contentDocument) hookDoc(frames[i].contentDocument);
        } catch (e) { }
      }
    } catch (e) { }
  }

  function watchDom(node) {
    try {
      if (!node || node.__bbObserved) return;
      node.__bbObserved = 1;
      var MO = window.MutationObserver || (node.defaultView && node.defaultView.MutationObserver);
      if (!MO) return;
      var mo = new MO(function (muts) {
        if (window.__bbPlayerDisabled) return;
        for (var i = 0; i < muts.length && i < 12; i++) {
          var nodes = muts[i].addedNodes || [];
          for (var j = 0; j < nodes.length && j < 12; j++) {
            var n = nodes[j];
            if (!n || n.nodeType !== 1) continue;
            if (n.tagName === 'VIDEO') {
              if (!n.__bbId) n.__bbId = String(Math.random()).slice(2);
              onVideo(n, false);
            } else if (n.querySelectorAll) {
              try {
                var vids = n.querySelectorAll('video');
                for (var k = 0; k < vids.length && k < 6; k++) onVideo(vids[k], false);
                hookIframesIn(n);
              } catch (e) { }
              try {
                var hosts = n.querySelectorAll('*');
                for (var h = 0; h < hosts.length && h < 400; h++) {
                  var sr = hosts[h].shadowRoot;
                  if (sr) { hookMediaRoot(sr); watchDom(sr); }
                }
                if (n.shadowRoot) { hookMediaRoot(n.shadowRoot); watchDom(n.shadowRoot); }
              } catch (e) { }
            }
          }
        }
      });
      mo.observe(node, { childList: true, subtree: true });
    } catch (e) { }
  }

  function hookDoc(doc) {
    try {
      if (!doc || doc.__bbPlayerHooked) return;
      doc.__bbPlayerHooked = 1;
      if (hookedDocs.indexOf(doc) < 0) hookedDocs.push(doc);

      doc.addEventListener('touchstart', markTap, true);
      doc.addEventListener('pointerdown', markTap, true);
      doc.addEventListener('mousedown', markTap, true);
      doc.addEventListener('keydown', markTap, true);
      doc.addEventListener('click', function (e) {
        markTap();
        handleTapGrab(e);
        setTimeout(function () { hookIframesIn(doc); }, 250);
      }, true);
      doc.addEventListener('touchend', function (e) {
        markTap();
        handleTapGrab(e);
      }, { capture: true, passive: false });

      hookMediaRoot(doc);

      doc.addEventListener('webkitbeginfullscreen', function (e) {
        if (e.target && e.target.tagName === 'VIDEO' && !isAdElement(e.target)) {
          onVideo(e.target, true);
        }
      }, true);

      function handleFs() {
        if (window.__bbPlayerDisabled) return;
        var fsEl = doc.fullscreenElement || doc.webkitFullscreenElement;
        if (!fsEl) return;
        var v = (fsEl.tagName === 'VIDEO') ? fsEl : (pickBestVideoIn(fsEl) || pickBestVideoIn(doc));
        if (v && !isAdElement(v)) onVideo(v, true);
      }
      doc.addEventListener('fullscreenchange', handleFs, true);
      doc.addEventListener('webkitfullscreenchange', handleFs, true);

      watchDom(doc);
    } catch (e) { }
  }

  function scanIframes() {
    hookIframesIn(document);
  }

  window.__bbTakeVideo = function (v, force) {
    return take(v, !!force);
  };

  window.__bbScanVideos = function () {
    hookDoc(document);
    scanIframes();
    if (window.__bbPlayerDisabled) return;
    try {
      var vids = localVideos();
      for (var i = 0; i < vids.length && i < 20; i++) {
        var v = vids[i];
        if (!v.paused && !isAdElement(v)) onVideo(v, false);
      }
    } catch (e) { }
  };

  window.__bbGrabVideo = function () {
    hookDoc(document);
    scanIframes();
    if (window.__bbPlayerDisabled) return false;
    try {
      if (isYouTubeHost()) {
        var ytv = localVideos();
        for (var yi = 0; yi < ytv.length && yi < 8; yi++) {
          if (tryTubeFrom(ytv[yi], true)) return true;
        }
        return false;
      }
      var vids = localVideos();
      for (var hd = 0; hd < hookedDocs.length; hd++) {
        var d = hookedDocs[hd];
        if (!d || d === document) continue;
        try {
          var more = deepQuery('video', d);
          for (var m = 0; m < more.length; m++) {
            if (vids.indexOf(more[m]) < 0) vids.push(more[m]);
          }
        } catch (e) { }
      }
      var ranked = [];
      for (var i = 0; i < vids.length; i++) {
        var v = vids[i];
        if (isAdElement(v)) continue;
        var src = pickSrc(v);
        if (isAdUrl(src)) continue;
        var r = v.getBoundingClientRect ? v.getBoundingClientRect() : { width: 0, height: 0 };
        if (r.width < 40 || r.height < 30) continue;
        var area = (r.width || 0) * (r.height || 0);
        var dDur = v.duration;
        var score = area;
        if (!v.paused) score += 100000000;
        if (!v.muted && v.volume > 0) score += 5000000;
        if (isFinite(dDur) && dDur >= 20) score += 100000;
        ranked.push({ v: v, score: score });
      }
      ranked.sort(function (a, b) { return b.score - a.score; });
      for (var j = 0; j < ranked.length && j < 6; j++) {
        var cand = ranked[j].v;
        if (!cand.__bbId) cand.__bbId = String(Math.random()).slice(2);
        var st = tryState[cand.__bbId];
        if (st && st.timer) { clearTimeout(st.timer); st.timer = null; }
        if (st) st.n = 0;
        var win = null;
        try { win = cand.ownerDocument && cand.ownerDocument.defaultView; } catch (e) { }
        var ok = false;
        if (win && win !== window && win.__bbTakeVideo) {
          try { ok = !!win.__bbTakeVideo(cand, true); } catch (e) { ok = false; }
        } else {
          ok = take(cand, true);
        }
        if (ok) return true;
      }
      // Wrapper page embedding a YouTube iframe: resolve via native tube helper.
      var ytFrame = findYouTubeFrame();
      if (ytFrame && window.BBPlayer && window.BBPlayer.openTube) {
        try {
          if (window.BBPlayer.openTube(ytFrame.url, ytFrame.title || document.title || '')) return true;
        } catch (e) { }
      }
      // No accessible <video> in this frame: let native use its best sniffed stream.
      try {
        if (window.BBPlayer && window.BBPlayer.open) {
          var perf = perfMediaUrl();
          if (window.BBPlayer.open('blob:' + (perf && !isAdUrl(perf) ? perf : ''), document.title || '', String(location.href || ''))) {
            return true;
          }
        }
      } catch (e) { }
      return false;
    } catch (e) {
      return false;
    }
  };

  patchShadow();
  installNetworkHooks();
  hookDoc(document);
  scanIframes();
  setTimeout(scanIframes, 1200);
  setInterval(function () {
    try {
      if (document.hidden || window.__bbPlayerDisabled) return;
      scanIframes();
      if (Date.now() - lastTap < WARM) {
        var vids = localVideos();
        for (var i = 0; i < vids.length && i < 12; i++) {
          var v = vids[i];
          if (!v.paused && !v.muted && v.volume > 0 && !isAdElement(v)) onVideo(v, false);
        }
      }
    } catch (e) { }
  }, 2500);
})();
