/* Playly — сайт: анимации, галерея, выбор системы, интерактивные карточки */
(() => {
  'use strict';
  const $ = (s, r = document) => r.querySelector(s);
  const $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const reduce = matchMedia('(prefers-reduced-motion: reduce)').matches;
  const fine = matchMedia('(hover: hover) and (pointer: fine)').matches;
  const hasIO = 'IntersectionObserver' in window;
  const REL = 'https://github.com/Aurum2347/Playly/releases/download/06.12.2026/';

  /* ---------- язык ---------- */
  const I18N = window.PlaylyI18n;
  const lang = () => (I18N && I18N.lang === 'en' ? 'en' : 'ru');
  const renderers = [];
  const onLang = (fn) => { renderers.push(fn); fn(lang()); };
  const renderAll = () => { const l = lang(); renderers.forEach((fn) => fn(l)); };

  const S = {
    ru: {
      dl: { windows: 'Скачать для Windows', android: 'Скачать для Android', linux: 'Скачать для Linux', none: 'Скачать Playly' },
      pc: {
        home: 'Главная: недавно прослушанное и подборки',
        nowplaying: 'Сейчас играет: фон в цветах обложки и визуализатор',
        tracks: 'Все треки: поиск, сортировка и действия с выделенными',
        playlist: 'Плейлист с обложкой и баннером',
        lyrics: 'Синхронный текст песни',
        eq: 'Эквалайзер на 15 полос и пресеты',
        themes: 'Светлая тема и выбор оформления',
        langs: 'Выбор языка: 38 настоящих и 6 шуточных',
        mini: 'Мини-плеер у трея',
      },
      phone: {
        home: 'Главная', player: 'Плеер', lyrics: 'Текст песни', eq: 'Эквалайзер',
        library: 'Медиатека', playlists: 'Плейлисты', themes: 'Темы', langs: 'Языки',
      },
      phoneAlt: (t) => `Playly на Android: ${t.toLowerCase()}`,
      open: (t) => `${t}: открыть крупно`,
    },
    en: {
      dl: { windows: 'Download for Windows', android: 'Download for Android', linux: 'Download for Linux', none: 'Download Playly' },
      pc: {
        home: 'Home: recently played and picks',
        nowplaying: 'Now playing: cover-tinted background and visualizer',
        tracks: 'All tracks: search, sorting and bulk actions',
        playlist: 'Playlist with cover and banner',
        lyrics: 'Synced lyrics',
        eq: '15-band equalizer and presets',
        themes: 'Light theme and appearance picker',
        langs: 'Language picker: 38 real and 6 joke ones',
        mini: 'Mini player by the tray',
      },
      phone: {
        home: 'Home', player: 'Player', lyrics: 'Lyrics', eq: 'Equalizer',
        library: 'Library', playlists: 'Playlists', themes: 'Themes', langs: 'Languages',
      },
      phoneAlt: (t) => `Playly on Android: ${t.toLowerCase()}`,
      open: (t) => `${t}: open larger`,
    },
  };

  /* ---------- система посетителя ---------- */
  const ua = navigator.userAgent || '';
  const plat = (navigator.userAgentData && navigator.userAgentData.platform) || navigator.platform || '';
  const os = /android/i.test(ua) ? 'android'
    : /win/i.test(plat) || /windows/i.test(ua) ? 'windows'
    : /linux|x11/i.test(plat + ua) && !/cros/i.test(ua) ? 'linux' : null;
  const FILES = { windows: 'Playly-2.1.0-Windows-x64.exe', android: 'Playly-2.1.0-Android.apk', linux: 'Playly-2.1.0-Linux-x86_64.AppImage' };
  const heroBtn = $('#hero-download');
  const heroLabel = $('#hero-download-label');
  if (os) {
    const card = $(`.platform[data-os="${os}"]`);
    if (card) card.classList.add('is-mine');
  }
  if (heroBtn && heroLabel) {
    onLang((l) => {
      heroBtn.href = os ? REL + FILES[os] : '#download';
      heroLabel.textContent = S[l].dl[os || 'none'];
    });
  }
  const heroImg = $('#stage .window img');
  if (heroImg && !/nowplaying\.webp$/.test(heroImg.getAttribute('src') || '')) heroImg.src = 'img/app/nowplaying.webp';

  /* ---------- шапка, прогресс, активный раздел ---------- */
  const header = $('.header');
  const bar = $('.progress');
  let ticking = false;
  const onScroll = () => {
    ticking = false;
    const y = scrollY;
    if (header) header.classList.toggle('is-scrolled', y > 24);
    const max = document.documentElement.scrollHeight - innerHeight;
    if (bar) bar.style.transform = `scaleX(${max > 0 ? Math.min(1, y / max) : 0})`;
  };
  addEventListener('scroll', () => { if (!ticking) { ticking = true; requestAnimationFrame(onScroll); } }, { passive: true });
  onScroll();

  const links = $$('.nav a');
  if (hasIO) {
    const spy = new IntersectionObserver((es) => {
      es.forEach((e) => {
        if (!e.isIntersecting) return;
        links.forEach((a) => a.classList.toggle('is-active', a.getAttribute('href') === '#' + e.target.id));
      });
    }, { rootMargin: '-45% 0px -50% 0px' });
    ['features', 'gallery', 'download', 'faq'].forEach((id) => { const el = document.getElementById(id); if (el) spy.observe(el); });
  }

  /* ---------- мобильное меню ---------- */
  const menuBtn = $('.menu-btn');
  const menuOpen = () => document.body.classList.contains('menu-open');
  const setMenu = (open) => {
    document.body.classList.toggle('menu-open', open);
    if (menuBtn) menuBtn.setAttribute('aria-expanded', String(open));
  };
  if (menuBtn) menuBtn.addEventListener('click', () => setMenu(!menuOpen()));
  links.forEach((a) => a.addEventListener('click', () => setMenu(false)));

  /* ---------- появление при прокрутке ---------- */
  const reveals = $$('.reveal');
  if (reduce || !hasIO) reveals.forEach((el) => el.classList.add('is-in'));
  else {
    $$('.bento .card, .roadmap .plan').forEach((el, i) => { if (!el.style.getPropertyValue('--d')) el.style.setProperty('--d', (i % 3) * 0.07 + 's'); });
    const io = new IntersectionObserver((es) => es.forEach((e) => {
      if (e.isIntersecting) { e.target.classList.add('is-in'); io.unobserve(e.target); }
    }), { rootMargin: '0px 0px -8% 0px', threshold: 0.08 });
    reveals.forEach((el) => io.observe(el));
  }

  /* ---------- счётчики (и серия в карточке статистики) ---------- */
  const countUp = (el, to, dur) => {
    const t0 = performance.now();
    const step = (t) => {
      const k = Math.min(1, (t - t0) / dur), v = Math.round(to * (1 - Math.pow(1 - k, 3)));
      el.textContent = v;
      if (k < 1) requestAnimationFrame(step);
    };
    el.textContent = '0';
    requestAnimationFrame(step);
  };
  if (!reduce && hasIO) {
    const cio = new IntersectionObserver((es) => es.forEach((e) => {
      if (!e.isIntersecting) return;
      cio.unobserve(e.target);
      const el = e.target;
      if (el.id === 'streak') countUp(el, 12, 1200);
      else countUp(el, +el.dataset.count, 1400);
    }), { threshold: 0.6 });
    $$('[data-count]').forEach((el) => cio.observe(el));
    const streak = $('#streak');
    if (streak) { streak.textContent = '0'; cio.observe(streak); }
  }

  /* ---------- подсветка карточек за курсором ---------- */
  if (fine) {
    $$('.card').forEach((c) => c.addEventListener('pointermove', (e) => {
      const r = c.getBoundingClientRect();
      c.style.setProperty('--mx', e.clientX - r.left + 'px');
      c.style.setProperty('--my', e.clientY - r.top + 'px');
    }, { passive: true }));
  }

  /* ---------- магнитные кнопки ---------- */
  const mags = $$('.magnetic');
  if (fine && !reduce && mags.length) {
    const PAD = 36, MAX = 8;
    const st = mags.map((el) => ({ el, x: 0, y: 0, on: false }));
    let px = 0, py = 0, mraf = 0;
    const clamp = (v) => Math.max(-MAX, Math.min(MAX, v));
    const tick = () => {
      mraf = 0;
      for (const s of st) {
        const r = s.el.getBoundingClientRect();
        if (!r.width) continue;
        const left = r.left - s.x, top = r.top - s.y;
        const inside = px > left - PAD && px < left + r.width + PAD && py > top - PAD && py < top + r.height + PAD;
        if (inside) {
          const cx = left + r.width / 2, cy = top + r.height / 2;
          s.x = clamp((px - cx) * 0.22); s.y = clamp((py - cy) * 0.3);
          s.el.style.transform = `translate(${s.x.toFixed(2)}px, ${s.y.toFixed(2)}px)`;
          s.on = true;
        } else if (s.on) {
          s.on = false; s.x = s.y = 0; s.el.style.transform = '';
        }
      }
    };
    document.addEventListener('pointermove', (e) => {
      if (e.pointerType && e.pointerType !== 'mouse' && e.pointerType !== 'pen') return;
      px = e.clientX; py = e.clientY;
      if (!mraf) mraf = requestAnimationFrame(tick);
    }, { passive: true });
    const release = () => st.forEach((s) => { if (s.on) { s.on = false; s.x = s.y = 0; s.el.style.transform = ''; } });
    document.documentElement.addEventListener('pointerleave', release);
    addEventListener('blur', release);
    addEventListener('scroll', () => { if (st.some((s) => s.on) && !mraf) mraf = requestAnimationFrame(tick); }, { passive: true });
  }

  /* ---------- наклон окна в hero ---------- */
  const stage = $('#stage');
  const heroSec = $('.hero');
  if (stage && heroSec && fine && !reduce) {
    const inner = $('.stage-inner', stage);
    let raf = 0, tx = 0, ty = 0;
    const apply = () => { raf = 0; if (inner) inner.style.transform = `rotateY(${tx}deg) rotateX(${ty}deg)`; };
    heroSec.addEventListener('pointermove', (e) => {
      const r = stage.getBoundingClientRect();
      tx = ((e.clientX - (r.left + r.width / 2)) / r.width) * 9;
      ty = -((e.clientY - (r.top + r.height / 2)) / r.height) * 7;
      if (!raf) raf = requestAnimationFrame(apply);
    }, { passive: true });
    heroSec.addEventListener('pointerleave', () => { tx = ty = 0; if (!raf) raf = requestAnimationFrame(apply); });
  }

  /* ---------- частицы ---------- */
  const cv = $('#particles');
  if (cv && !reduce && cv.getContext) {
    const ctx = cv.getContext('2d');
    const colors = ['255,255,255', '220,220,220', '180,180,180', '140,140,140'];
    let w = 0, h = 0, dpr = 1, parts = [], running = false, visible = true, last = 0;
    const resize = () => {
      dpr = Math.min(2, devicePixelRatio || 1);
      w = cv.clientWidth; h = cv.clientHeight;
      cv.width = Math.round(w * dpr); cv.height = Math.round(h * dpr);
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      const n = Math.round(Math.min(70, (w * h) / 22000));
      parts = Array.from({ length: n }, () => ({
        x: Math.random() * w, y: Math.random() * h, r: Math.random() * 1.8 + 0.4,
        vx: (Math.random() - 0.5) * 0.12, vy: -(Math.random() * 0.25 + 0.05),
        a: Math.random() * 0.5 + 0.15, p: Math.random() * Math.PI * 2, c: colors[(Math.random() * colors.length) | 0],
      }));
    };
    const frame = (t) => {
      if (!running) return;
      const dt = Math.min(50, t - (last || t)); last = t;
      ctx.clearRect(0, 0, w, h);
      for (const q of parts) {
        q.x += q.vx * dt * 0.06; q.y += q.vy * dt * 0.06; q.p += dt * 0.002;
        if (q.y < -10) { q.y = h + 10; q.x = Math.random() * w; }
        if (q.x < -10) q.x = w + 10; else if (q.x > w + 10) q.x = -10;
        ctx.globalAlpha = q.a * (0.6 + 0.4 * Math.sin(q.p));
        ctx.fillStyle = `rgb(${q.c})`;
        ctx.beginPath(); ctx.arc(q.x, q.y, q.r, 0, 6.283); ctx.fill();
      }
      requestAnimationFrame(frame);
    };
    const sync = () => {
      const should = visible && !document.hidden;
      if (should && !running) { running = true; last = 0; requestAnimationFrame(frame); }
      else if (!should) running = false;
    };
    resize();
    let rt = 0;
    addEventListener('resize', () => { clearTimeout(rt); rt = setTimeout(resize, 150); }, { passive: true });
    document.addEventListener('visibilitychange', sync);
    if (hasIO) new IntersectionObserver((es) => { visible = es[0].isIntersecting; sync(); }).observe(cv);
    sync();
  }

  /* видимость элемента на экране (для зацикленных анимаций карточек) */
  const watch = (el, cb, threshold = 0.25) => {
    if (!el) return;
    if (!hasIO) { cb(true); return; }
    new IntersectionObserver((es) => cb(es[es.length - 1].isIntersecting), { threshold }).observe(el);
  };

  /* ---------- галерея ---------- */
  const PC = ['home', 'nowplaying', 'tracks', 'playlist', 'lyrics', 'eq', 'themes', 'langs', 'mini'];
  const PHONE = ['home', 'player', 'lyrics', 'eq', 'library', 'playlists', 'themes', 'langs'];
  const pcImg = (n) => `img/app/${n}.webp`;
  const phImg = (n) => `img/mobile/${n}.webp`;
  const pcText = (i) => S[lang()].pc[PC[i]];
  const phText = (i) => S[lang()].phone[PHONE[i]];
  const thumbs = $('#pc-thumbs');
  const mainImg = $('#pc-main-img');
  const cap = $('#pc-caption');
  const plist = $('#phone-list');
  let current = 0;
  let lbState = null; /* { kind: 'pc'|'phone', i } — для перевода подписи в лайтбоксе */

  if (thumbs && mainImg && cap) {
    PC.forEach((n, i) => {
      const b = document.createElement('button');
      b.type = 'button'; b.className = 'thumb';
      b.setAttribute('aria-current', String(i === current));
      const src = n === 'mini' ? pcImg(n) : `img/app/${n}-sm.webp`;
      b.innerHTML = `<img src="${src}" alt="" loading="lazy" width="800" height="500"><span></span>`;
      b.addEventListener('click', () => show(i));
      thumbs.appendChild(b);
    });
    mainImg.src = pcImg(PC[current]);
    onLang((l) => {
      $$('.thumb', thumbs).forEach((b, i) => {
        const t = S[l].pc[PC[i]];
        b.setAttribute('aria-label', t);
        $('span', b).textContent = t.split(':')[0];
      });
      const t = S[l].pc[PC[current]];
      mainImg.alt = t; cap.textContent = t;
    });
  }
  let swapT = 0;
  function show(i) {
    if (i === current || !mainImg) return;
    current = i;
    const n = PC[i];
    $$('.thumb', thumbs).forEach((b, k) => b.setAttribute('aria-current', String(k === i)));
    const swap = () => { const t = pcText(current); mainImg.src = pcImg(n); mainImg.alt = t; cap.textContent = t; };
    if (reduce) { swap(); return; }
    mainImg.style.opacity = '0';
    clearTimeout(swapT);
    swapT = setTimeout(() => {
      swap();
      const done = () => { mainImg.style.opacity = '1'; };
      if (mainImg.complete) done(); else mainImg.addEventListener('load', done, { once: true });
    }, 200);
  }
  const pcMain = $('#pc-main');
  if (pcMain) pcMain.addEventListener('click', () => openLb('pc', current));

  if (plist) {
    PHONE.forEach((n, i) => {
      const f = document.createElement('figure');
      f.innerHTML = `<button type="button"><div class="phone"><img src="${phImg(n)}" alt="" loading="lazy" width="540" height="1136"></div></button><figcaption></figcaption>`;
      $('button', f).addEventListener('click', () => openLb('phone', i));
      plist.appendChild(f);
    });
    onLang((l) => {
      $$('figure', plist).forEach((f, i) => {
        const t = S[l].phone[PHONE[i]];
        $('button', f).setAttribute('aria-label', S[l].open(t));
        $('img', f).alt = S[l].phoneAlt(t);
        $('figcaption', f).textContent = t;
      });
    });
  }

  /* вкладки */
  const tabs = $$('.tabs [role="tab"]');
  const pill = $('.tabs .pill');
  const placePill = () => {
    const t = tabs.find((x) => x.getAttribute('aria-selected') === 'true');
    if (!t || !pill) return;
    pill.style.width = t.offsetWidth + 'px';
    pill.style.transform = `translateX(${t.offsetLeft}px)`;
  };
  const select = (t) => {
    tabs.forEach((x) => {
      const on = x === t;
      x.setAttribute('aria-selected', String(on));
      x.tabIndex = on ? 0 : -1;
      const p = document.getElementById(x.getAttribute('aria-controls'));
      if (p) p.hidden = !on;
    });
    placePill();
  };
  tabs.forEach((t, i) => {
    t.addEventListener('click', () => select(t));
    t.addEventListener('keydown', (e) => {
      if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
      const n = tabs[(i + (e.key === 'ArrowRight' ? 1 : tabs.length - 1)) % tabs.length];
      select(n); n.focus();
    });
  });
  placePill();
  addEventListener('resize', placePill, { passive: true });
  if (document.fonts) document.fonts.ready.then(placePill);
  /* ширина вкладок меняется вместе с языком */
  onLang(() => requestAnimationFrame(placePill));

  /* ---------- лайтбокс ---------- */
  const lb = $('#lightbox');
  const lbImg = $('#lightbox-img');
  const lbCap = $('#lightbox-cap');
  const lbClose = lb && $('.close', lb);
  let lastFocus = null, lbT = 0;
  const lbText = () => (lbState ? (lbState.kind === 'pc' ? pcText(lbState.i) : phText(lbState.i)) : '');
  function openLb(kind, i) {
    if (!lb) return;
    clearTimeout(lbT);
    lbState = { kind, i };
    lastFocus = document.activeElement;
    const t = lbText();
    lbImg.src = kind === 'pc' ? pcImg(PC[i]) : phImg(PHONE[i]);
    lbImg.alt = t; lbCap.textContent = t;
    lb.hidden = false;
    requestAnimationFrame(() => lb.classList.add('is-open'));
    document.body.style.overflow = 'hidden';
    if (lbClose) lbClose.focus();
  }
  function closeLb() {
    if (!lb || lb.hidden) return;
    lb.classList.remove('is-open');
    document.body.style.overflow = '';
    lbState = null;
    lbT = setTimeout(() => { lb.hidden = true; }, reduce ? 0 : 300);
    if (lastFocus && lastFocus.focus) lastFocus.focus();
  }
  if (lb) {
    lb.addEventListener('click', (e) => { if (e.target === lb || e.target.closest('.close')) closeLb(); });
    onLang(() => { if (lbState) { const t = lbText(); lbImg.alt = t; lbCap.textContent = t; } });
  }

  /* ---------- карточка «Оформление»: светлая/тёмная ---------- */
  const themeCard = $('#theme-card');
  const themeFlip = $('#theme-flip');
  if (themeCard && themeFlip) {
    let userTouched = false, themeTimer = 0;
    const flipTheme = () => {
      const light = !themeCard.classList.contains('is-light');
      themeCard.classList.toggle('is-light', light);
      themeFlip.setAttribute('aria-pressed', String(light));
    };
    const stopAuto = () => { clearInterval(themeTimer); themeTimer = 0; };
    themeFlip.addEventListener('click', () => { userTouched = true; stopAuto(); flipTheme(); });
    if (!reduce) {
      watch(themeCard, (vis) => {
        if (userTouched) return;
        if (vis && !themeTimer) themeTimer = setInterval(() => { if (!document.hidden) flipTheme(); }, 4000);
        else if (!vis) stopAuto();
      });
    }
  }

  /* ---------- карточка «44 языка»: бегущие приветствия ---------- */
  const hello = $('#hello');
  if (hello) {
    const HELLO = ['Привет', 'Hello', 'Hola', 'Bonjour', 'Hallo', 'Ciao', 'Olá', 'こんにちは', '안녕하세요', '你好', 'مرحبا', 'Merhaba', 'Сәлем', 'Salve', 'Ahoy!'];
    let hi = 0, helloTimer = 0;
    const nextHello = () => {
      hi = (hi + 1) % HELLO.length;
      const old = $$('span', hello).filter((s) => !s.classList.contains('out'));
      const n = document.createElement('span');
      n.className = 'in';
      n.textContent = HELLO[hi];
      if (/[؀-ۿ]/.test(HELLO[hi])) n.dir = 'rtl';
      if (reduce) { old.forEach((s) => s.remove()); hello.appendChild(n); return; }
      old.forEach((s) => {
        s.classList.remove('in'); s.classList.add('out');
        setTimeout(() => s.remove(), 600);
      });
      hello.appendChild(n);
    };
    const startHello = () => { if (!helloTimer) helloTimer = setInterval(() => { if (!document.hidden) nextHello(); }, 1600); };
    const stopHello = () => { clearInterval(helloTimer); helloTimer = 0; };
    let helloVis = false;
    if (!reduce) watch(hello, (vis) => { helloVis = vis; if (vis) startHello(); else stopHello(); });
    const ill = hello.closest('.ill') || hello;
    ill.addEventListener('click', () => {
      nextHello();
      if (helloVis) { stopHello(); startHello(); }
    });
  }

  /* ---------- режим стримера ---------- */
  const streamer = $('#streamer-demo');
  const streamerToggle = $('#streamer-toggle');
  if (streamer && streamerToggle) {
    const sOn = $('.s-on', streamer);
    const sOff = $('.s-off', streamer);
    const setStreamer = (on) => {
      streamer.classList.toggle('is-on', on);
      streamerToggle.setAttribute('aria-checked', String(on));
      if (sOn) sOn.setAttribute('aria-hidden', String(!on));
      if (sOff) sOff.setAttribute('aria-hidden', String(on));
    };
    setStreamer(false);
    streamerToggle.addEventListener('click', () => setStreamer(!streamer.classList.contains('is-on')));
  }

  /* ---------- раскрывающиеся блоки: плавно ---------- */
  const EASE = 'cubic-bezier(.2,.7,.2,1)';
  $$('details').forEach((d) => {
    const sum = $(':scope > summary', d);
    const ans = $(':scope > .ans', d);
    if (!sum || !ans) return;
    d.classList.toggle('is-open', d.open);
    let anim = null;
    const finish = () => { anim = null; ans.style.overflow = ''; };
    sum.addEventListener('click', (e) => {
      e.preventDefault();
      const closing = anim ? anim.dir === 'open' : d.open;
      d.classList.toggle('is-open', !closing);
      if (reduce || typeof ans.animate !== 'function') {
        if (anim) { anim.a.onfinish = null; anim.a.cancel(); finish(); }
        d.open = !closing;
        return;
      }
      const from = anim ? ans.getBoundingClientRect().height : (d.open ? ans.offsetHeight : 0);
      if (anim) { anim.a.onfinish = null; anim.a.cancel(); }
      ans.style.overflow = 'hidden';
      if (closing) {
        const a = ans.animate([{ height: from + 'px', opacity: 1 }, { height: '0px', opacity: 0 }], { duration: 280, easing: EASE });
        anim = { a, dir: 'close' };
        a.onfinish = () => { d.open = false; finish(); };
      } else {
        d.open = true;
        const to = ans.scrollHeight;
        const a = ans.animate([{ height: from + 'px', opacity: from ? 1 : 0 }, { height: to + 'px', opacity: 1 }], { duration: 380, easing: EASE });
        anim = { a, dir: 'open' };
        a.onfinish = finish;
      }
    });
  });

  /* ---------- клавиатура ---------- */
  addEventListener('keydown', (e) => {
    if (e.key === 'Escape') {
      if (lb && !lb.hidden) { closeLb(); return; }
      if (menuOpen()) {
        setMenu(false);
        const nav = $('#nav');
        if (menuBtn && nav && nav.contains(document.activeElement)) menuBtn.focus();
      }
    }
    if (e.key === 'Tab' && lb && !lb.hidden && lbClose) { e.preventDefault(); lbClose.focus(); }
  });

  /* ---------- перевод JS-строк ---------- */
  if (I18N && typeof I18N.on === 'function') I18N.on(renderAll);
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', renderAll, { once: true });
})();
