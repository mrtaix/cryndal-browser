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

/* Cryndal Browser — পেজে ভিডিও চলা শুরু হলে বা ফুলস্ক্রিন হলে অ্যাপের নিজের প্লেয়ারে নিয়ে যায়। */
(function () {
  if (window.__bbPlayerOn) {
    if (window.__bbScanVideos && !window.__bbPlayerDisabled) window.__bbScanVideos();
    return;
  }
  window.__bbPlayerOn = 1;

  var taken = 0;
  var lastHref = location.href;
  var WARM = 30000;
  var lastTap = 0;
  var tries = {};
  var hookedDocs = [];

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

  function globalMediaUrls() {
    var out = [];
    function pushRaw(u) {
      var d = direct(u);
      if (d) out.push(d);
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
    return out;
  }

  function perfMediaUrl() {
    try {
      var globals = globalMediaUrls();
      for (var g = 0; g < globals.length; g++) {
        var gu = globals[g];
        var glow = gu.toLowerCase();
        if (/\.m3u8(\?|$)|\.mpd(\?|$)/i.test(glow)) return gu;
      }
      var entries = performance.getEntriesByType('resource');
      var bestStream = '';
      var fallback = '';
      for (var i = entries.length - 1; i >= 0; i--) {
        var name = entries[i] && entries[i].name;
        if (!name) continue;
        var u = direct(name);
        if (!u) continue;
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
        var gl2 = gu2.toLowerCase();
        if (/\.(mp4|m4v|webm|mkv|mov)(\?|$)/i.test(gl2)) return gu2;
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
    if (root.tagName === 'VIDEO') return root;
    try {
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
      var minW = Math.min(220, Math.max(140, vw * 0.4));
      return r.width >= minW && r.height >= 80;
    } catch (e) {
      return false;
    }
  }

  function take(v, force) {
    checkHref();
    if (window.__bbPlayerDisabled || !v) return false;
    if (!window.BBPlayer || !window.BBPlayer.open) return false;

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
      var engaged = largePlaying && (!isFinite(d) || d >= 3);
      if (!engaged && now - lastTap > WARM) return false;
    }

    var blob = isBlob(v.currentSrc) || isBlob(v.src) || isBlob(v.getAttribute && v.getAttribute('src'));
    var u = pickSrc(v);
    var perf = perfMediaUrl();
    var payload = '';
    if (blob) {
      // hls.js / MSE: native side prefers the sniffed master playlist, perf URL is the fallback.
      payload = 'blob:' + (perf || '');
    } else if (u) {
      payload = u;
    } else if (force) {
      payload = perf || 'blob:';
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
    doc.addEventListener('click', function () {
      markTap();
      setTimeout(scanIframes, 250);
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
        if (!isYouTubeHost()) onVideo(e.target, true);
      }
    }, true);

    function handleFs() {
      if (window.__bbPlayerDisabled || isYouTubeHost()) return;
      var fsEl = doc.fullscreenElement || doc.webkitFullscreenElement;
      if (!fsEl) return;
      var v = findVideoDeep(fsEl) || findVideoDeep(doc);
      if (v) onVideo(v, true);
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

  window.__bbScanVideos = function () {
    hookDoc(document);
    scanIframes();
    if (window.__bbPlayerDisabled || isYouTubeHost()) return;
    try {
      var vids = document.querySelectorAll('video');
      var any = false;
      for (var i = 0; i < vids.length; i++) {
        if (!vids[i].paused) {
          any = true;
          if (!vids[i].muted) onVideo(vids[i], false);
        }
      }
      if (!any && vids.length) onVideo(vids[0], true);
    } catch (e) { }
  };

  window.__bbGrabVideo = function () {
    hookDoc(document);
    scanIframes();
    if (window.__bbPlayerDisabled || isYouTubeHost()) return false;
    try {
      var vids = document.querySelectorAll('video');
      var best = null;
      var bestArea = -1;
      for (var i = 0; i < vids.length; i++) {
        var r = vids[i].getBoundingClientRect ? vids[i].getBoundingClientRect() : { width: 0, height: 0 };
        var area = (r.width || 0) * (r.height || 0);
        if (!vids[i].paused && area > 0) { best = vids[i]; break; }
        if (area > bestArea) { bestArea = area; best = vids[i]; }
      }
      if (!best) return false;
      tries[best.__bbId || (best.__bbId = String(Math.random()).slice(2))] = 0;
      return take(best, true);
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
