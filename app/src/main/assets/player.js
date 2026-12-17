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
 * - Auto-captures only a large, unmuted, actively playing video shortly after a user gesture.
 * - Tapping a video element force-captures that exact video.
 * - Ads (ad networks, ad containers, ad iframes) are ignored on purpose.
 */
(function () {
  if (window.__bbPlayerOn) {
    if (window.__bbScanVideos && !window.__bbPlayerDisabled) window.__bbScanVideos();
    return;
  }
  window.__bbPlayerOn = 1;

  var taken = 0;
  var lastHref = location.href;
  var WARM = 12000;
  var lastTap = 0;
  var lastGrabTap = 0;
  var tries = {};
  var hookedDocs = [];

  var AD_HOST_RE = /(^|\.)(doubleclick\.net|googlesyndication\.com|googleadservices\.com|adservice\.google\.com|imasdk\.googleapis\.com|adsrvr\.org|adnxs\.com|pubmatic\.com|rubiconproject\.com|criteo\.com|taboola\.com|outbrain\.com|mgid\.com|propellerads\.com|popads\.net|onclickads\.net|popcash\.net|adsterra\.com|hilltopads\.net|juicyads\.com|exoclick\.com|exosrv\.com|trafficjunky\.net|trafficstars\.com|bidvertiser\.com|revcontent\.com|zergnet\.com|adform\.net|smartadserver\.com|spotxchange\.com|springserve\.com|aniview\.com|connatix\.com|teads\.tv|vidoomy\.com|primis\.tech|media\.net|clickadu\.com|adcash\.com|adroll\.com|yieldmo\.com)$/i;
  var AD_PATH_RE = /(^|[\/_.?=&-])(ads?|advert(isement|ising)?|adserver|adservice|adunit|adtag|ad_tag|adslot|ad_slot|vast|vmap|vpaid|preroll|midroll|postroll|pre-roll|videoad|video-ad|banner-ad|ad_type|googleads|adsbygoogle|ad_?break)([\/_.?=&-]|$)/i;
  var AD_ELEMENT_RE = /(^|[-_\s])(ads?|adsbygoogle|advert(isement|ising)?|ad[-_]?(container|wrapper|wrap|slot|unit|tag|box|banner|overlay|layer|area|space|frame)|banner[-_]?ad|sponsor(ed)?|video[-_]?ads?|google[-_]?ads|dfp|gpt[-_]?ad|preroll|midroll|postroll|popunder|interstitial)([-_\s]|$)/i;

  function checkHref() {
    if (location.href !== lastHref) {
      lastHref = location.href;
      taken = 0;
    }
  }

  function isYouTubeHost() {
    return /(^|\.)(youtube\.com|youtu\.be|youtube-nocookie\.com)$/i.test(location.hostname || '');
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

  function isAdElement(el) {
    try {
      if (!el) return false;
      var cur = el;
      for (var i = 0; cur && cur.nodeType === 1 && i < 9; i++, cur = cur.parentElement) {
        var idc = ((cur.id || '') + ' ' + classString(cur)).trim();
        if (idc && AD_ELEMENT_RE.test(idc)) return true;
        if (cur.tagName === 'INS' && /adsbygoogle/i.test(classString(cur))) return true;
        if (cur.getAttribute) {
          if (cur.getAttribute('data-ad') !== null || cur.getAttribute('data-ad-slot') !== null) return true;
          var srcAttr = cur.getAttribute('src') || cur.getAttribute('data-src') || cur.getAttribute('data-hls') || cur.getAttribute('data-mp4') || '';
          if (srcAttr && isAdUrl(srcAttr)) return true;
        }
      }
      var v = el.tagName === 'VIDEO' ? el : (el.querySelector ? el.querySelector('video') : null);
      if (v) {
        if (v.getAttribute && v.getAttribute('data-ad') !== null) return true;
        var s = direct(v.currentSrc) || direct(v.src) || '';
        if (s && isAdUrl(s)) return true;
      }
    } catch (e) { }
    return false;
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
          if (pl && typeof pl.currentSrc === 'function') pushRaw(pl.currentSrc());
        }
      }
    } catch (e) { }
    return out;
  }

  function perfMediaUrl() {
    try {
      var globals = globalMediaUrls();
      for (var g = 0; g < globals.length; g++) {
        var gu = globals[g];
        if (/\.m3u8(\?|$)|\.mpd(\?|$)/i.test(gu)) return gu;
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
        if (/\.(ts|m4s|cmfv|cmfa|vtt|srt|jpg|jpeg|png|webp|gif|js|css|json)$/i.test(path)) continue;
        if (/googlevideo\.com\/videoplayback/i.test(low) && /[?&]range=/i.test(low)) continue;
        if (/\.(m3u8|mpd)$/i.test(path) || /[?&/](format|type)=hls\b/i.test(low)) {
          if (!bestStream) bestStream = u;
          if (/master|playlist|index/i.test(path)) return u;
          continue;
        }
        if (!fallback && (/\.(mp4|m4v|webm|mkv|mov)$/i.test(path) || entries[i].initiatorType === 'video')) {
          fallback = u;
        }
      }
      if (bestStream) return bestStream;
      for (var g2 = 0; g2 < globals.length; g2++) {
        var gu2 = globals[g2];
        if (/\.(mp4|m4v|webm|mkv|mov)(\?|$)/i.test(gu2)) return gu2;
      }
      return fallback;
    } catch (e) {
      return '';
    }
  }

  function pickSrc(v) {
    if (!v) return '';
    var attrs = ['currentSrc', 'src'];
    for (var i = 0; i < attrs.length; i++) {
      var s = direct(v[attrs[i]]);
      if (s) return s;
    }
    var dAttrs = ['data-hls', 'data-mp4', 'data-video-src', 'data-src', 'data-url'];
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

  function findVideoDeep(root) {
    if (!root) return null;
    try {
      if (root.tagName === 'VIDEO') return root;
      var vids = root.querySelectorAll ? root.querySelectorAll('video') : [];
      var best = null;
      var bestArea = -1;
      for (var i = 0; i < vids.length; i++) {
        var r = vids[i].getBoundingClientRect ? vids[i].getBoundingClientRect() : { width: 0, height: 0 };
        var area = (r.width || 0) * (r.height || 0);
        if (!vids[i].paused) return vids[i];
        if (area >= bestArea) {
          bestArea = area;
          best = vids[i];
        }
      }
      if (best) return best;
    } catch (e) { }
    return null;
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

  function take(v, force) {
    checkHref();
    if (window.__bbPlayerDisabled || !v) return false;
    if (!window.BBPlayer || !window.BBPlayer.open) return false;
    if (isAdElement(v)) return false;

    var now = Date.now();
    var cooldown = force ? 700 : 2500;
    if (v.__bbLastOpen && now - v.__bbLastOpen < cooldown) return false;

    var r = v.getBoundingClientRect ? v.getBoundingClientRect() : null;
    var largePlaying = !v.paused && isLargePlayer(v);
    if (!force) {
      if (isYouTubeHost()) return false;
      if (taken >= 20) return false;
      if (v.muted || v.volume === 0) return false;
      var d = v.duration;
      if (isFinite(d) && d > 0 && d < 3) return false;
      if (r && r.width > 0 && r.height > 0 && (r.width < 90 || r.height < 54)) return false;
      if (!largePlaying) return false;
      if (now - lastTap > WARM) return false;
    }

    var rawSrc = pickSrc(v);
    var blob = isBlob(v.currentSrc) || isBlob(v.src) || isBlob(v.getAttribute && v.getAttribute('src'));
    var perf = perfMediaUrl();
    var payload = '';
    if (blob) {
      // hls.js / MSE: native side resolves the best non-ad sniffed stream (fallback is used first).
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
      ok = !!window.BBPlayer.open(payload, document.title || '');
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

  function tryLater(v, force) {
    if (window.__bbPlayerDisabled || !v) return;
    if (!v.__bbId) v.__bbId = String(Math.random()).slice(2);
    if (take(v, !!force)) return;
    var n = tries[v.__bbId] || 0;
    var delays = [150, 500, 1200, 2500, 4500, 6000];
    if (n >= delays.length) return;
    tries[v.__bbId] = n + 1;
    setTimeout(function () {
      if (!v.__bbLastOpen) tryLater(v, !!force);
    }, delays[n]);
  }

  function onVideo(v, force) {
    if (!v || v.tagName !== 'VIDEO') return;
    if (!v.__bbId) v.__bbId = String(Math.random()).slice(2);
    if (force) {
      tries[v.__bbId] = 0;
    }
    tryLater(v, !!force);
  }

  function markTap() {
    lastTap = Date.now();
  }

  function videoAtPoint(x, y) {
    if (typeof x !== 'number' || typeof y !== 'number') return null;
    try {
      var stack = document.elementsFromPoint ? document.elementsFromPoint(x, y) : [document.elementFromPoint(x, y)];
      for (var i = 0; i < stack.length && i < 12; i++) {
        var el = stack[i];
        if (!el) continue;
        if (el.tagName === 'VIDEO') return el;
        var cur = el;
        for (var depth = 0; cur && cur.nodeType === 1 && depth < 6; depth++, cur = cur.parentElement) {
          if (cur.tagName === 'VIDEO') return cur;
          var vids = cur.querySelectorAll ? cur.querySelectorAll('video') : [];
          for (var j = 0; j < vids.length && j < 3; j++) {
            var v = vids[j];
            var r = v.getBoundingClientRect ? v.getBoundingClientRect() : null;
            if (r && x >= r.left && x <= r.right && y >= r.top && y <= r.bottom && r.width > 30 && r.height > 30) {
              return v;
            }
          }
        }
      }
    } catch (e) { }
    return null;
  }

  function isControlTarget(t) {
    try {
      return !!(t && t.closest && t.closest('button,input,select,textarea,a[href],[role="button"],[role="slider"],[role="menuitem"],[role="checkbox"]'));
    } catch (e) {
      return false;
    }
  }

  function handleTapGrab(e) {
    if (window.__bbPlayerDisabled || isYouTubeHost()) return;
    var now = Date.now();
    if (now - lastGrabTap < 350) return;
    var x = null, y = null;
    if (e.changedTouches && e.changedTouches.length) {
      x = e.changedTouches[0].clientX;
      y = e.changedTouches[0].clientY;
    } else if (typeof e.clientX === 'number') {
      x = e.clientX;
      y = e.clientY;
    }
    if (x === null || y === null) return;
    markTap();
    var v = videoAtPoint(x, y);
    if (!v || isAdElement(v)) return;
    if (isControlTarget(e.target)) return;
    lastGrabTap = now;
    if (!v.__bbId) v.__bbId = String(Math.random()).slice(2);
    setTimeout(function () {
      if (!v.isConnected || window.__bbPlayerDisabled) return;
      tries[v.__bbId] = 0;
      take(v, true);
    }, 50);
  }

  function watchDom(doc) {
    try {
      if (!doc || doc.__bbObserved) return;
      doc.__bbObserved = 1;
      var root = doc.documentElement || doc;
      if (!root || !doc.defaultView || !doc.defaultView.MutationObserver) return;
      var mo = new doc.defaultView.MutationObserver(function (muts) {
        if (window.__bbPlayerDisabled) return;
        for (var i = 0; i < muts.length && i < 12; i++) {
          var nodes = muts[i].addedNodes || [];
          for (var j = 0; j < nodes.length && j < 12; j++) {
            var n = nodes[j];
            if (!n || n.nodeType !== 1) continue;
            if (n.tagName === 'VIDEO') {
              onVideo(n, false);
            } else if (n.querySelectorAll) {
              try {
                var vids = n.querySelectorAll('video');
                for (var k = 0; k < vids.length && k < 6; k++) onVideo(vids[k], false);
                var ifr = n.querySelectorAll('iframe');
                for (var f = 0; f < ifr.length && f < 6; f++) {
                  try { if (ifr[f].contentDocument) hookDoc(ifr[f].contentDocument); } catch (e) { }
                }
              } catch (e) { }
            }
          }
        }
      });
      mo.observe(root, { childList: true, subtree: true });
    } catch (e) { }
  }

  function videoEvent(e, force) {
    var v = e && e.target;
    if (!v || v.tagName !== 'VIDEO') return;
    if (force || (!v.paused && !v.muted && v.volume > 0)) onVideo(v, !!force);
  }

  function hookDoc(doc) {
    if (!doc || hookedDocs.indexOf(doc) >= 0) return;
    hookedDocs.push(doc);

    doc.addEventListener('touchstart', markTap, true);
    doc.addEventListener('pointerdown', markTap, true);
    doc.addEventListener('mousedown', markTap, true);
    doc.addEventListener('click', function (e) {
      markTap();
      handleTapGrab(e);
      setTimeout(scanIframes, 250);
    }, true);
    doc.addEventListener('touchend', function (e) {
      markTap();
      handleTapGrab(e);
    }, true);
    doc.addEventListener('keydown', markTap, true);

    ['play', 'playing', 'canplay', 'loadeddata', 'durationchange', 'seeked'].forEach(function (ev) {
      doc.addEventListener(ev, function (e) { videoEvent(e, false); }, true);
    });

    doc.addEventListener('loadedmetadata', function (e) {
      var v = e.target;
      if (v && v.tagName === 'VIDEO' && !v.paused) onVideo(v, false);
    }, true);

    doc.addEventListener('volumechange', function (e) {
      var v = e.target;
      if (v && v.tagName === 'VIDEO' && !v.paused && !v.muted && v.volume > 0) {
        onVideo(v, false);
      }
    }, true);

    doc.addEventListener('webkitbeginfullscreen', function (e) {
      if (e.target && e.target.tagName === 'VIDEO') {
        if (!isYouTubeHost() && !isAdElement(e.target)) onVideo(e.target, true);
      }
    }, true);

    function handleFs() {
      if (window.__bbPlayerDisabled || isYouTubeHost()) return;
      var fsEl = doc.fullscreenElement || doc.webkitFullscreenElement;
      if (!fsEl) return;
      var v = findVideoDeep(fsEl) || findVideoDeep(doc);
      if (v && !isAdElement(v)) onVideo(v, true);
    }
    doc.addEventListener('fullscreenchange', handleFs, true);
    doc.addEventListener('webkitfullscreenchange', handleFs, true);

    watchDom(doc);
  }

  function scanIframes() {
    try {
      var frames = document.querySelectorAll('iframe');
      for (var i = 0; i < frames.length && i < 12; i++) {
        try {
          if (frames[i].contentDocument) hookDoc(frames[i].contentDocument);
        } catch (e) { }
      }
    } catch (e) { }
  }

  function allVideos() {
    var out = [];
    function collect(doc) {
      try {
        var vids = doc.querySelectorAll('video');
        for (var i = 0; i < vids.length; i++) {
          if (out.indexOf(vids[i]) < 0) out.push(vids[i]);
        }
      } catch (e) { }
    }
    collect(document);
    for (var i = 0; i < hookedDocs.length; i++) {
      try { if (hookedDocs[i] && hookedDocs[i] !== document) collect(hookedDocs[i]); } catch (e) { }
    }
    return out;
  }

  window.__bbScanVideos = function () {
    hookDoc(document);
    scanIframes();
    if (window.__bbPlayerDisabled || isYouTubeHost()) return;
    try {
      var vids = document.querySelectorAll('video');
      for (var i = 0; i < vids.length; i++) {
        if (!vids[i].paused && !vids[i].muted && vids[i].volume > 0 && !isAdElement(vids[i])) {
          onVideo(vids[i], false);
        }
      }
    } catch (e) { }
  };

  window.__bbGrabVideo = function () {
    hookDoc(document);
    scanIframes();
    if (window.__bbPlayerDisabled || isYouTubeHost()) return false;
    try {
      var vids = allVideos();
      var ranked = [];
      for (var i = 0; i < vids.length; i++) {
        var v = vids[i];
        if (isAdElement(v)) continue;
        var src = pickSrc(v);
        if (isAdUrl(src)) continue;
        var r = v.getBoundingClientRect ? v.getBoundingClientRect() : { width: 0, height: 0 };
        var area = (r.width || 0) * (r.height || 0);
        if (r.width < 40 || r.height < 30) continue;
        var d = v.duration;
        var score = area;
        if (!v.paused) score += 100000000;
        if (!v.muted && v.volume > 0) score += 5000000;
        if (isFinite(d) && d >= 20) score += 100000;
        ranked.push({ v: v, score: score, playing: !v.paused });
      }
      ranked.sort(function (a, b) { return b.score - a.score; });
      for (var j = 0; j < ranked.length && j < 6; j++) {
        var cand = ranked[j].v;
        if (!cand.__bbId) cand.__bbId = String(Math.random()).slice(2);
        tries[cand.__bbId] = 0;
        if (take(cand, true)) return true;
      }
      // No accessible <video> (e.g. cross-origin iframe): ask native side to use the best sniffed stream.
      try {
        if (window.BBPlayer && window.BBPlayer.open) {
          var perf = perfMediaUrl();
          if (window.BBPlayer.open('blob:' + (perf && !isAdUrl(perf) ? perf : ''), document.title || '')) {
            return true;
          }
        }
      } catch (e) { }
      return false;
    } catch (e) {
      return false;
    }
  };

  hookDoc(document);
  scanIframes();
  setTimeout(scanIframes, 1200);
  setInterval(function () {
    try {
      if (!document.hidden) scanIframes();
    } catch (e) { }
  }, 2500);
})();
