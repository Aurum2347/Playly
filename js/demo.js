/* Playly site demo player: WebAudio generative music, 15-band EQ, lyrics, visualizer. */
(function () {
  'use strict';
  var player = document.getElementById('player');
  if (!player) return;
  function $(id) { return document.getElementById(id); }
  var I18N = window.PlaylyI18n;
  function lang() { return (I18N && I18N.lang === 'en') ? 'en' : 'ru'; }

  var UI = {
    ru: { play: 'Играть', pause: 'Пауза', hz: 'Гц', db: 'дБ' },
    en: { play: 'Play', pause: 'Pause', hz: 'Hz', db: 'dB' }
  };

  var TRACKS = [
    { name: { ru: 'Ночной город', en: 'Night City' }, bpm: 92, chords: [[57, 1], [53, 0], [48, 0], [55, 0]],
      arp: [0, 1, 2, 3, 2, 1, 0, 2, 0, 1, 2, 3, 2, 1, 2, 3], kick: [0, 8, 11], bass: [0, 3, 8, 14], hat: [2, 6, 10, 14], seed: 0,
      lyrics: {
        ru: ['Это демо прямо в браузере', 'Музыка рождается на лету', 'Покрутите эквалайзер справа', 'Поднимите басы на 63 Гц',
          'Включите моно и сравните', 'Попробуйте скорость 1.5×', 'А дома Playly играет ваши файлы'],
        en: ['This demo plays right in your browser', 'The music is made on the fly', 'Try the equalizer on the right',
          'Push the bass at 63 Hz', 'Switch on mono and compare', 'Try the 1.5× speed', 'At home Playly plays your own files'] } },
    { name: { ru: 'Утренний свет', en: 'Morning Light' }, bpm: 118, chords: [[50, 1], [58, 0], [53, 0], [48, 0]],
      arp: [0, 2, 1, 3, 0, 2, 1, 3, 0, 2, 1, 3, 2, 1, 0, 1], kick: [0, 4, 8, 12], bass: [0, 2, 6, 8, 10, 14], hat: [2, 6, 10, 14, 15], seed: 1,
      lyrics: {
        ru: ['Доброе утро, это Playly', 'Нажмите «Вокал» в пресетах', 'Слышите, как стало ярче?', 'Теперь «Высокие» для блеска',
          'Строки текста идут в такт', 'Листайте очередь ниже', 'Следующий трек уже ждёт'],
        en: ['Good morning, this is Playly', 'Press Vocal in the presets', 'Hear how it got brighter?', 'Now Treble for some sparkle',
          'Lyrics move along in time', 'Check the queue below', 'The next track is waiting'] } },
    { name: { ru: 'Тихий дождь', en: 'Quiet Rain' }, bpm: 76, chords: [[48, 0], [55, 0], [57, 1], [53, 0]],
      arp: [0, 1, 2, 1, 3, 2, 1, 2, 0, 2, 3, 2, 1, 2, 0, 1], kick: [0, 10], bass: [0, 7, 10], hat: [4, 12], seed: 2,
      lyrics: {
        ru: ['Тише, это «Тихий дождь»', 'Замедлите до 0.5×', 'Высота звука не меняется', 'Опустите высокие частоты',
          'Кривая сверху покажет звук', 'Пробел ставит на паузу', 'Спасибо, что попробовали Playly'],
        en: ['Hush, this is Quiet Rain', 'Slow it down to 0.5×', 'The pitch stays the same', 'Lower the high frequencies',
          'The curve above shows the sound', 'Space bar pauses the music', 'Thanks for trying Playly'] } }
  ];
  var BARS = 16, STEPS = BARS * 16;
  TRACKS.forEach(function (t) { t.dur = BARS * 4 * 60 / t.bpm; });

  var FREQS = [25, 40, 63, 100, 160, 250, 400, 630, 1000, 1600, 2500, 4000, 6300, 10000, 16000];
  var PRESETS = {
    flat: [0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
    bass: [7, 6.5, 6, 5, 3.5, 2, 0.5, 0, 0, 0, 0, 0, 0, 0, 0],
    vocal: [-3, -3, -2, -1, 0, 1.5, 3, 4, 4.5, 4, 3, 1.5, 0, -1, -2],
    treble: [0, 0, 0, 0, 0, 0, 0, 0.5, 1.5, 2.5, 3.5, 5, 6, 6.5, 7]
  };
  var gains = PRESETS.flat.slice();

  function fmt(s) { s = Math.max(0, Math.floor(s)); return Math.floor(s / 60) + ':' + ('0' + (s % 60)).slice(-2); }
  function fLabel(f) { return f >= 1000 ? (f / 1000) + 'k' : String(f); }
  function mtof(m) { return 440 * Math.pow(2, (m - 69) / 12); }
  function chordNotes(c) { var r = c[0]; return [r, r + (c[1] ? 3 : 4), r + 7, r + 12]; }

  function coverArt(i) {
    var a = [[30, 28, 210], [68, 32, 40], [50, 70, 300]][i];
    return 'radial-gradient(circle at ' + a[0] + '% ' + a[1] + '%, rgba(255,255,255,.85), rgba(255,255,255,0) 32%),' +
      'radial-gradient(circle at ' + (100 - a[0]) + '% ' + (100 - a[1]) + '%, rgba(255,255,255,.35), rgba(255,255,255,0) 45%),' +
      'repeating-radial-gradient(circle at 50% 50%, rgba(255,255,255,.07) 0 2px, rgba(0,0,0,0) 2px 9px),' +
      'conic-gradient(from ' + a[2] + 'deg at 50% 50%, #111, #8a8a8a, #1c1c1c, #e6e6e6, #333, #b5b5b5, #111)';
  }

  /* ---------- audio graph (built on first click) ---------- */
  var ctx = null, bus, filters = [], analyser, master, noiseBuf, pans = {}, mono = false;
  function makeFilter(c, f, i) {
    var b = c.createBiquadFilter();
    b.type = i === 0 ? 'lowshelf' : (i === FREQS.length - 1 ? 'highshelf' : 'peaking');
    b.frequency.value = f;
    if (b.type === 'peaking') b.Q.value = 1.4;
    b.gain.value = gains[i];
    return b;
  }
  function buildGraph() {
    var AC = window.AudioContext || window.webkitAudioContext;
    if (!AC) return false;
    ctx = new AC();
    bus = ctx.createGain();
    var prev = bus;
    FREQS.forEach(function (f, i) { var b = makeFilter(ctx, f, i); prev.connect(b); prev = b; filters.push(b); });
    analyser = ctx.createAnalyser();
    analyser.fftSize = 512;
    analyser.smoothingTimeConstant = 0.78;
    master = ctx.createGain();
    master.gain.value = 0.2;
    prev.connect(analyser); analyser.connect(master); master.connect(ctx.destination);
    var defs = { arpL: -0.6, arpR: 0.6, hat: 0.25, kick: 0, bass: 0, pad: 0 };
    Object.keys(defs).forEach(function (k) {
      var p = ctx.createStereoPanner ? ctx.createStereoPanner() : ctx.createGain();
      p.base = defs[k];
      if (p.pan) p.pan.value = mono ? 0 : defs[k];
      p.connect(bus);
      pans[k] = p;
    });
    noiseBuf = ctx.createBuffer(1, ctx.sampleRate * 0.25, ctx.sampleRate);
    var d = noiseBuf.getChannelData(0);
    for (var i = 0; i < d.length; i++) d[i] = Math.random() * 2 - 1;
    return true;
  }
  function applyMono() {
    Object.keys(pans).forEach(function (k) {
      var p = pans[k];
      if (p.pan) p.pan.setTargetAtTime(mono ? 0 : p.base, ctx.currentTime, 0.03);
    });
  }

  function env(g, t, peak, a, d) {
    g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(peak, t + a);
    g.gain.exponentialRampToValueAtTime(0.0001, t + a + d);
  }
  function arpNote(m, t, len, out) {
    var g = ctx.createGain(), lp = ctx.createBiquadFilter(), o1 = ctx.createOscillator(), o2 = ctx.createOscillator(), g2 = ctx.createGain();
    o1.type = 'triangle'; o2.type = 'sawtooth';
    o1.frequency.value = o2.frequency.value = mtof(m);
    o2.detune.value = 6;
    g2.gain.value = 0.18;
    lp.type = 'lowpass'; lp.frequency.value = 2400; lp.Q.value = 0.7;
    o1.connect(g); o2.connect(g2); g2.connect(lp); lp.connect(g); g.connect(out);
    env(g, t, 0.32, 0.006, len);
    o1.start(t); o2.start(t); o1.stop(t + len + 0.05); o2.stop(t + len + 0.05);
  }
  function bassNote(m, t, len) {
    var g = ctx.createGain(), o = ctx.createOscillator(), lp = ctx.createBiquadFilter();
    o.type = 'sawtooth'; o.frequency.value = mtof(m);
    lp.type = 'lowpass'; lp.frequency.setValueAtTime(700, t); lp.frequency.exponentialRampToValueAtTime(160, t + len);
    o.connect(lp); lp.connect(g); g.connect(pans.bass);
    env(g, t, 0.5, 0.01, len);
    o.start(t); o.stop(t + len + 0.05);
  }
  function kick(t) {
    var g = ctx.createGain(), o = ctx.createOscillator();
    o.type = 'sine';
    o.frequency.setValueAtTime(120, t); o.frequency.exponentialRampToValueAtTime(45, t + 0.18);
    o.connect(g); g.connect(pans.kick);
    env(g, t, 0.9, 0.004, 0.32);
    o.start(t); o.stop(t + 0.4);
  }
  function hat(t, accent) {
    var s = ctx.createBufferSource(), hp = ctx.createBiquadFilter(), g = ctx.createGain();
    s.buffer = noiseBuf;
    hp.type = 'highpass'; hp.frequency.value = 7000;
    s.connect(hp); hp.connect(g); g.connect(pans.hat);
    env(g, t, accent ? 0.16 : 0.08, 0.002, 0.05);
    s.start(t); s.stop(t + 0.1);
  }
  function pad(notes, t, len) {
    var g = ctx.createGain(), lp = ctx.createBiquadFilter();
    lp.type = 'lowpass'; lp.frequency.value = 1100;
    lp.connect(g); g.connect(pans.pad);
    g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(0.06, t + len * 0.3);
    g.gain.exponentialRampToValueAtTime(0.0001, t + len * 1.05);
    notes.slice(0, 3).forEach(function (m, i) {
      var o = ctx.createOscillator();
      o.type = 'sine'; o.frequency.value = mtof(m); o.detune.value = (i - 1) * 5;
      o.connect(lp); o.start(t); o.stop(t + len * 1.1);
    });
  }

  /* ---------- transport ---------- */
  var cur = 0, playing = false, speed = 1, posStep = 0, anchorStep = 0, anchorTime = 0, nextStep = 0, nextTime = 0;
  var timer = 0, suspendTimer = 0, playToken = 0;
  function rate() { return TRACKS[cur].bpm * speed / 15; }
  function pos() {
    if (playing && ctx && anchorTime) return Math.min(STEPS, anchorStep + (ctx.currentTime - anchorTime) * rate());
    return posStep;
  }
  function anchor(s) {
    anchorStep = s; anchorTime = ctx.currentTime;
    nextStep = Math.ceil(s - 1e-6);
    nextTime = anchorTime + (nextStep - s) / rate() + 0.01;
  }
  function scheduleStep(i, t) {
    var tr = TRACKS[cur], bar = Math.floor(i / 16), st = i % 16, sd = 1 / rate();
    var notes = chordNotes(tr.chords[bar % 4]);
    var intro = bar < 2, outro = bar === BARS - 1;
    if (st === 0) pad(notes, t, sd * 16);
    if (!(intro && st % 2)) arpNote(notes[tr.arp[st]] + 12 + (bar % 8 >= 4 && st % 4 === 3 ? 12 : 0), t, sd * 1.7, st % 2 ? pans.arpR : pans.arpL);
    if (!intro && tr.kick.indexOf(st) >= 0) kick(t);
    if (bar > 0 && tr.bass.indexOf(st) >= 0) bassNote(notes[0] - 12, t, sd * (st === 0 ? 3 : 1.8));
    if (!intro && !outro && tr.hat.indexOf(st) >= 0) hat(t, st % 4 === 2);
  }
  function tick() {
    if (!playing || !ctx) return;
    var horizon = ctx.currentTime + 0.12;
    while (nextTime < horizon && nextStep < STEPS) {
      scheduleStep(nextStep, Math.max(nextTime, ctx.currentTime));
      nextStep++;
      nextTime += 1 / rate();
    }
    if (pos() >= STEPS) loadTrack((cur + 1) % TRACKS.length);
  }
  function play() {
    if (playing) return;
    if (!ctx && !buildGraph()) return;
    playing = true;
    clearTimeout(suspendTimer);
    var token = ++playToken;
    anchorTime = 0;
    if (posStep >= STEPS) posStep = 0;
    var go = function () {
      if (token !== playToken || !playing) return;
      master.gain.cancelScheduledValues(ctx.currentTime);
      master.gain.setValueAtTime(0.0001, ctx.currentTime);
      master.gain.exponentialRampToValueAtTime(0.2, ctx.currentTime + 0.08);
      anchor(posStep);
      clearInterval(timer);
      timer = setInterval(tick, 25);
      tick();
    };
    var p = ctx.resume && ctx.resume();
    if (p && p.then) p.then(go, go); else go();
    renderState();
    startViz();
  }
  function pause() {
    if (!playing) return;
    posStep = pos();
    playing = false;
    playToken++;
    clearInterval(timer);
    if (ctx) {
      var t = ctx.currentTime;
      master.gain.cancelScheduledValues(t);
      master.gain.setValueAtTime(master.gain.value, t);
      master.gain.exponentialRampToValueAtTime(0.0001, t + 0.09);
      suspendTimer = setTimeout(function () { if (!playing && ctx.suspend) ctx.suspend(); }, 140);
    }
    renderState();
  }
  function seekTo(s) {
    posStep = Math.max(0, Math.min(STEPS - 0.01, s));
    if (playing && ctx && anchorTime) anchor(posStep);
    renderTime(true);
  }
  function setSpeed(v) {
    if (playing && ctx && anchorTime) { var s = pos(); speed = v; anchor(s); } else speed = v;
  }
  function loadTrack(i) {
    cur = (i + TRACKS.length) % TRACKS.length;
    posStep = 0;
    if (playing && ctx && anchorTime) anchor(0);
    renderTrack();
  }

  /* ---------- UI ---------- */
  var elTitle = $('pl-title'), elArtist = $('pl-artist'), elCur = $('pl-cur'), elDur = $('pl-dur'), seek = $('pl-seek');
  var elPlay = $('pl-play'), elQueue = $('pl-queue'), elLyrics = $('pl-lyrics'), elCover = $('pl-cover');
  var lyricIdx = -2;
  var reduced = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  function renderQueue() {
    if (!elQueue) return;
    var l = lang(), html = '';
    TRACKS.forEach(function (t, i) {
      html += '<li><button type="button" data-i="' + i + '"' + (i === cur ? ' aria-current="true"' : '') +
        '><b>' + t.name[l] + '</b><span>' + fmt(t.dur) + '</span></button></li>';
    });
    elQueue.innerHTML = html;
  }
  function renderLyrics() {
    if (!elLyrics) return;
    var lines = TRACKS[cur].lyrics[lang()], html = '';
    lines.forEach(function (s) { html += '<li>' + s + '</li>'; });
    elLyrics.innerHTML = html;
    elLyrics.scrollTop = 0;
    lyricIdx = -2;
  }
  function renderTrack() {
    var t = TRACKS[cur], l = lang();
    if (elTitle) elTitle.textContent = t.name[l];
    if (elArtist) elArtist.textContent = 'Playly Demo';
    if (elDur) elDur.textContent = fmt(t.dur);
    if (elCover && elCover.firstElementChild) elCover.firstElementChild.style.background = coverArt(cur);
    renderQueue();
    renderLyrics();
    renderTime(true);
  }
  function renderState() {
    player.classList.toggle('is-playing', playing);
    if (elPlay) elPlay.setAttribute('aria-label', UI[lang()][playing ? 'pause' : 'play']);
  }
  function renderLyricLine(sec) {
    if (!elLyrics) return;
    var items = elLyrics.children, n = items.length;
    if (!n) return;
    var idx = Math.min(n - 1, Math.floor(sec / TRACKS[cur].dur * n));
    if (idx === lyricIdx) return;
    lyricIdx = idx;
    for (var i = 0; i < n; i++) {
      items[i].classList.toggle('is-on', i === idx);
      items[i].classList.toggle('is-past', i < idx);
    }
    var li = items[idx], first = items[0];
    var top = li.offsetTop - first.offsetTop - (elLyrics.clientHeight - li.offsetHeight) / 2;
    top = Math.max(0, top);
    if (elLyrics.scrollTo && !reduced) elLyrics.scrollTo({ top: top, behavior: 'smooth' });
    else elLyrics.scrollTop = top;
  }
  var lastSec = -1;
  function renderTime(force) {
    var t = TRACKS[cur], frac = Math.min(1, pos() / STEPS), sec = frac * t.dur;
    if (seek) {
      seek.value = String(Math.round(frac * 1000));
      seek.style.setProperty('--p', (frac * 100).toFixed(2) + '%');
    }
    if (force || Math.floor(sec) !== lastSec) {
      lastSec = Math.floor(sec);
      if (elCur) elCur.textContent = fmt(sec);
      if (seek) seek.setAttribute('aria-valuetext', fmt(sec) + ' / ' + fmt(t.dur));
    }
    renderLyricLine(sec);
  }
  /* time UI ticks slowly even when the visualizer is off-screen */
  setInterval(function () { if (playing) renderTime(false); }, 200);

  if (elPlay) elPlay.addEventListener('click', function () { if (playing) pause(); else play(); });
  var prevBtn = $('pl-prev'), nextBtn = $('pl-next');
  if (prevBtn) prevBtn.addEventListener('click', function () {
    if (pos() / STEPS * TRACKS[cur].dur > 3) seekTo(0); else loadTrack(cur - 1);
  });
  if (nextBtn) nextBtn.addEventListener('click', function () { loadTrack(cur + 1); });
  if (elQueue) elQueue.addEventListener('click', function (e) {
    var b = e.target.closest && e.target.closest('button[data-i]');
    if (!b) return;
    var i = +b.getAttribute('data-i');
    if (i !== cur) loadTrack(i);
    play();
  });
  if (seek) {
    seek.addEventListener('input', function () { seekTo(seek.value / 1000 * STEPS); });
    seek.addEventListener('change', function () { seekTo(seek.value / 1000 * STEPS); });
  }

  /* ---------- visualizer ---------- */
  var viz = $('pl-viz'), vctx = viz && viz.getContext ? viz.getContext('2d') : null;
  var vizVisible = false, raf = 0, freqData = null, levels = [], vw = 0, vh = 0, dpr = 1;
  function sizeCanvas(c) {
    var r = c.getBoundingClientRect(), d = Math.min(window.devicePixelRatio || 1, 2);
    var w = Math.max(1, Math.round(r.width * d)), h = Math.max(1, Math.round(r.height * d));
    if (c.width !== w || c.height !== h) { c.width = w; c.height = h; }
    return { w: w, h: h, d: d };
  }
  function bar(g, x, y, w, h, r) {
    if (h <= 0) return;
    r = Math.min(r, w / 2, h / 2);
    g.beginPath();
    if (g.roundRect) g.roundRect(x, y, w, h, r); else g.rect(x, y, w, h);
    g.fill();
  }
  function drawViz(now) {
    if (!vctx) return;
    var s = sizeCanvas(viz); vw = s.w; vh = s.h; dpr = s.d;
    var gap = 3 * dpr, n = Math.max(16, Math.min(72, Math.floor(vw / (9 * dpr)))), bw = (vw - gap * (n - 1)) / n;
    var base = vh * 0.76, maxH = base - 2 * dpr;
    if (playing && analyser) {
      if (!freqData) freqData = new Uint8Array(analyser.frequencyBinCount);
      analyser.getByteFrequencyData(freqData);
    }
    var bins = freqData ? freqData.length : 256, t = (now || 0) / 1000;
    vctx.clearRect(0, 0, vw, vh);
    for (var i = 0; i < n; i++) {
      var target;
      if (playing && freqData) {
        var a = Math.floor(Math.pow(i / n, 1.7) * bins * 0.72), b = Math.max(a + 1, Math.floor(Math.pow((i + 1) / n, 1.7) * bins * 0.72));
        var sum = 0;
        for (var k = a; k < b; k++) sum += freqData[k];
        target = Math.pow(sum / (b - a) / 255, 1.25) * (0.75 + 0.5 * i / n);
      } else {
        target = 0.06 + 0.05 * (Math.sin(t * 1.3 + i * 0.32) + 1) * (0.6 + 0.4 * Math.sin(t * 0.7 - i * 0.11));
      }
      var lv = levels[i] || 0;
      lv += (target - lv) * (target > lv ? 0.5 : 0.14);
      levels[i] = lv;
      var h = Math.max(2 * dpr, Math.min(1, lv) * maxH), x = i * (bw + gap);
      vctx.fillStyle = 'rgba(255,255,255,' + (0.55 + 0.45 * Math.min(1, lv * 1.6)).toFixed(3) + ')';
      bar(vctx, x, base - h, bw, h, bw / 2);
      vctx.fillStyle = 'rgba(255,255,255,0.1)';
      bar(vctx, x, base + 3 * dpr, bw, Math.min(h * 0.32, vh - base - 3 * dpr), bw / 2);
    }
  }
  function loop(now) {
    raf = 0;
    drawViz(now);
    if (vizVisible && !document.hidden && !(reduced && !playing)) raf = requestAnimationFrame(loop);
  }
  function startViz() { if (!raf && vctx && vizVisible && !document.hidden) raf = requestAnimationFrame(loop); }
  function stopViz() { if (raf) cancelAnimationFrame(raf); raf = 0; }
  if (vctx) {
    if ('IntersectionObserver' in window) {
      new IntersectionObserver(function (es) {
        vizVisible = es[0].isIntersecting;
        if (vizVisible) startViz(); else stopViz();
      }).observe(viz);
    } else { vizVisible = true; startViz(); }
    document.addEventListener('visibilitychange', function () { if (document.hidden) stopViz(); else startViz(); });
  }

  /* ---------- equalizer ---------- */
  var bandsEl = $('eq-bands'), presetsEl = $('eq-presets'), curve = $('eq-curve'), inputs = [];
  var cctx = curve && curve.getContext ? curve.getContext('2d') : null, mirror = [], fPts = null, curveReady = false;
  function dbText(v) { return (v > 0 ? '+' : '') + (+v).toFixed(1).replace(/\.0$/, '') + ' ' + UI[lang()].db; }
  function bandLabels() {
    inputs.forEach(function (inp, i) {
      inp.setAttribute('aria-label', FREQS[i] + ' ' + UI[lang()].hz);
      inp.setAttribute('aria-valuetext', dbText(gains[i]));
    });
  }
  function buildBands() {
    if (!bandsEl) return;
    var html = '';
    FREQS.forEach(function (f, i) {
      html += '<div class="band"><input type="range" class="band-in" min="-12" max="12" step="0.5" orient="vertical" value="' +
        gains[i] + '" data-i="' + i + '"><span class="band-f">' + fLabel(f) + '</span></div>';
    });
    bandsEl.innerHTML = html;
    inputs = Array.prototype.slice.call(bandsEl.querySelectorAll('.band-in'));
    bandLabels();
    bandsEl.addEventListener('input', function (e) {
      var i = e.target.getAttribute && e.target.getAttribute('data-i');
      if (i == null) return;
      setGain(+i, +e.target.value);
      markPreset(null);
      drawCurve();
    });
  }
  function setGain(i, v) {
    gains[i] = v;
    if (inputs[i]) inputs[i].setAttribute('aria-valuetext', dbText(v));
    if (mirror[i]) mirror[i].gain.value = v;
    if (ctx && filters[i]) filters[i].gain.setTargetAtTime(v, ctx.currentTime, 0.03);
  }
  function markPreset(name) {
    if (!presetsEl) return;
    var bs = presetsEl.querySelectorAll('button[data-preset]');
    for (var i = 0; i < bs.length; i++) bs[i].setAttribute('aria-pressed', bs[i].getAttribute('data-preset') === name ? 'true' : 'false');
  }
  if (presetsEl) presetsEl.addEventListener('click', function (e) {
    var b = e.target.closest && e.target.closest('button[data-preset]');
    if (!b || !PRESETS[b.getAttribute('data-preset')]) return;
    PRESETS[b.getAttribute('data-preset')].forEach(function (v, i) { setGain(i, v); if (inputs[i]) inputs[i].value = v; });
    markPreset(b.getAttribute('data-preset'));
    drawCurve();
  });
  function initCurve() {
    var OAC = window.OfflineAudioContext || window.webkitOfflineAudioContext;
    if (!OAC || !cctx) return;
    try {
      var oc = new OAC(1, 128, 44100);
      FREQS.forEach(function (f, i) { mirror.push(makeFilter(oc, f, i)); });
      fPts = new Float32Array(200);
      for (var i = 0; i < 200; i++) fPts[i] = 20 * Math.pow(1000, i / 199);
      curveReady = true;
    } catch (err) { curveReady = false; }
  }
  function drawCurve() {
    if (!curveReady) return;
    var s = sizeCanvas(curve), w = s.w, h = s.h, d = s.d, n = fPts.length;
    var mag = new Float32Array(n), ph = new Float32Array(n), tot = new Float32Array(n);
    mirror.forEach(function (f) {
      f.getFrequencyResponse(fPts, mag, ph);
      for (var i = 0; i < n; i++) tot[i] += 20 * Math.log(Math.max(mag[i], 1e-6)) / Math.LN10;
    });
    var pad = 6 * d, mid = h / 2, k = (h / 2 - pad) / 15;
    cctx.clearRect(0, 0, w, h);
    cctx.strokeStyle = 'rgba(255,255,255,0.18)'; cctx.lineWidth = d;
    if (cctx.setLineDash) cctx.setLineDash([4 * d, 5 * d]);
    cctx.beginPath(); cctx.moveTo(0, mid); cctx.lineTo(w, mid); cctx.stroke();
    if (cctx.setLineDash) cctx.setLineDash([]);
    cctx.beginPath();
    for (var i = 0; i < n; i++) {
      var x = i / (n - 1) * w, y = mid - Math.max(-15, Math.min(15, tot[i])) * k;
      if (i) cctx.lineTo(x, y); else cctx.moveTo(x, y);
    }
    var gr = cctx.createLinearGradient(0, 0, 0, h);
    gr.addColorStop(0, 'rgba(255,255,255,0.26)'); gr.addColorStop(1, 'rgba(255,255,255,0)');
    cctx.save(); cctx.lineTo(w, h); cctx.lineTo(0, h); cctx.closePath(); cctx.fillStyle = gr; cctx.fill(); cctx.restore();
    cctx.beginPath();
    for (var j = 0; j < n; j++) {
      var xx = j / (n - 1) * w, yy = mid - Math.max(-15, Math.min(15, tot[j])) * k;
      if (j) cctx.lineTo(xx, yy); else cctx.moveTo(xx, yy);
    }
    cctx.strokeStyle = '#fff'; cctx.lineWidth = 2 * d; cctx.lineJoin = 'round'; cctx.stroke();
  }

  /* ---------- speed, mono, keyboard, language, init ---------- */
  var speedEl = $('speed'), monoEl = $('mono');
  if (speedEl) speedEl.addEventListener('click', function (e) {
    var b = e.target.closest && e.target.closest('button[data-speed]');
    if (!b) return;
    setSpeed(parseFloat(b.getAttribute('data-speed')) || 1);
    var bs = speedEl.querySelectorAll('button[data-speed]');
    for (var i = 0; i < bs.length; i++) bs[i].setAttribute('aria-pressed', bs[i] === b ? 'true' : 'false');
  });
  if (monoEl) monoEl.addEventListener('click', function () {
    mono = !mono;
    monoEl.setAttribute('aria-checked', mono ? 'true' : 'false');
    if (ctx) applyMono();
  });
  function isSpace(e) { return e.key === ' ' || e.code === 'Space' || e.key === 'Spacebar'; }
  function spaceTarget(e) {
    var t = e.target;
    if (!t || !player.contains(t)) return false;
    if (t.tagName === 'INPUT' && t.type === 'range') return false;
    return !e.altKey && !e.ctrlKey && !e.metaKey;
  }
  player.addEventListener('keydown', function (e) {
    if (!isSpace(e) || !spaceTarget(e)) return;
    e.preventDefault();
    if (e.repeat) return;
    if (playing) pause(); else play();
  });
  /* keep Space from also clicking the focused button (fires on keyup in some browsers) */
  player.addEventListener('keyup', function (e) { if (isSpace(e) && spaceTarget(e)) e.preventDefault(); });

  function onLang() {
    var t = TRACKS[cur];
    if (elTitle) elTitle.textContent = t.name[lang()];
    renderQueue();
    renderLyrics();
    renderState();
    renderTime(true);
    bandLabels();
  }
  if (I18N && typeof I18N.on === 'function') I18N.on(onLang);

  renderTrack();
  renderState();
  buildBands();
  initCurve();
  drawCurve();
  drawViz(0);
  var redraw = function () { drawCurve(); if (!raf) drawViz(performance.now()); };
  if ('ResizeObserver' in window) {
    var ro = new ResizeObserver(redraw);
    if (curve) ro.observe(curve);
    if (viz) ro.observe(viz);
  } else window.addEventListener('resize', redraw);
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(redraw, function () {});
})();
