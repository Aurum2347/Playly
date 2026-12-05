/* Playly — сайт: анимации, галерея, выбор системы */
(() => {
  'use strict';
  const $ = (s, r = document) => r.querySelector(s);
  const $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const reduce = matchMedia('(prefers-reduced-motion: reduce)').matches;
  const fine = matchMedia('(hover: hover) and (pointer: fine)').matches;
  const REL = 'https://github.com/Aurum2347/Playly/releases/download/06.12.2026/';

  /* ---------- система посетителя ---------- */
  const ua = navigator.userAgent || '';
  const plat = (navigator.userAgentData && navigator.userAgentData.platform) || navigator.platform || '';
  const os = /android/i.test(ua) ? 'android'
    : /win/i.test(plat) || /windows/i.test(ua) ? 'windows'
    : /linux|x11/i.test(plat + ua) && !/cros/i.test(ua) ? 'linux' : null;
  const hero = { windows: ['Playly-2.1.0-Windows-x64.exe', 'Скачать для Windows'],
    android: ['Playly-2.1.0-Android.apk', 'Скачать для Android'],
    linux: ['Playly-2.1.0-Linux-x86_64.AppImage', 'Скачать для Linux'] };
  if (os) {
    $('#hero-download').href = REL + hero[os][0];
    $('#hero-download-label').textContent = hero[os][1];
    const card = $(`.platform[data-os="${os}"]`);
    if (card) card.classList.add('is-mine');
  }

  /* ---------- шапка, прогресс, активный раздел ---------- */
  const header = $('.header');
  const bar = $('.progress');
  let ticking = false;
  const onScroll = () => {
    ticking = false;
    const y = scrollY;
    header.classList.toggle('is-scrolled', y > 24);
    const max = document.documentElement.scrollHeight - innerHeight;
    bar.style.transform = `scaleX(${max > 0 ? Math.min(1, y / max) : 0})`;
  };
  addEventListener('scroll', () => { if (!ticking) { ticking = true; requestAnimationFrame(onScroll); } }, { passive: true });
  onScroll();

  const links = $$('.nav a');
  const spy = new IntersectionObserver((es) => {
    es.forEach((e) => {
      if (!e.isIntersecting) return;
      links.forEach((a) => a.classList.toggle('is-active', a.getAttribute('href') === '#' + e.target.id));
    });
  }, { rootMargin: '-45% 0px -50% 0px' });
  ['new', 'gallery', 'android', 'download', 'plans'].forEach((id) => { const el = document.getElementById(id); if (el) spy.observe(el); });

  /* ---------- мобильное меню ---------- */
  const menuBtn = $('.menu-btn');
  const setMenu = (open) => { document.body.classList.toggle('menu-open', open); menuBtn.setAttribute('aria-expanded', String(open)); };
  menuBtn.addEventListener('click', () => setMenu(!document.body.classList.contains('menu-open')));
  links.forEach((a) => a.addEventListener('click', () => setMenu(false)));

  /* ---------- появление при прокрутке ---------- */
  const reveals = $$('.reveal');
  if (reduce || !('IntersectionObserver' in window)) reveals.forEach((el) => el.classList.add('is-in'));
  else {
    $$('.bento .card, .roadmap .plan').forEach((el, i) => { if (!el.style.getPropertyValue('--d')) el.style.setProperty('--d', (i % 3) * 0.07 + 's'); });
    const io = new IntersectionObserver((es) => es.forEach((e) => {
      if (e.isIntersecting) { e.target.classList.add('is-in'); io.unobserve(e.target); }
    }), { rootMargin: '0px 0px -8% 0px', threshold: 0.08 });
    reveals.forEach((el) => io.observe(el));
  }

  /* ---------- счётчики ---------- */
  if (!reduce) {
    const cio = new IntersectionObserver((es) => es.forEach((e) => {
      if (!e.isIntersecting) return;
      cio.unobserve(e.target);
      const el = e.target, to = +el.dataset.count, t0 = performance.now(), dur = 1400;
      const step = (t) => {
        const k = Math.min(1, (t - t0) / dur), v = Math.round(to * (1 - Math.pow(1 - k, 3)));
        el.textContent = v;
        if (k < 1) requestAnimationFrame(step);
      };
      requestAnimationFrame(step);
    }), { threshold: 0.6 });
    $$('[data-count]').forEach((el) => cio.observe(el));
  }

  /* ---------- подсветка карточек за курсором ---------- */
  if (fine) {
    $$('.card').forEach((c) => c.addEventListener('pointermove', (e) => {
      const r = c.getBoundingClientRect();
      c.style.setProperty('--mx', e.clientX - r.left + 'px');
      c.style.setProperty('--my', e.clientY - r.top + 'px');
    }, { passive: true }));
  }

  /* ---------- наклон окна в hero ---------- */
  const stage = $('#stage');
  if (stage && fine && !reduce) {
    const inner = $('.stage-inner', stage);
    let raf = 0, tx = 0, ty = 0;
    const apply = () => { raf = 0; inner.style.transform = `rotateY(${tx}deg) rotateX(${ty}deg)`; };
    $('.hero').addEventListener('pointermove', (e) => {
      const r = stage.getBoundingClientRect();
      tx = ((e.clientX - (r.left + r.width / 2)) / r.width) * 9;
      ty = -((e.clientY - (r.top + r.height / 2)) / r.height) * 7;
      if (!raf) raf = requestAnimationFrame(apply);
    }, { passive: true });
    $('.hero').addEventListener('pointerleave', () => { tx = ty = 0; if (!raf) raf = requestAnimationFrame(apply); });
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
    new IntersectionObserver((es) => { visible = es[0].isIntersecting; sync(); }).observe(cv);
    sync();
  }

  /* ---------- галерея ---------- */
  const PC = [
    ['home', 'Главная: недавно прослушанное и подборки'],
    ['nowplaying', 'Сейчас играет: фон в цветах обложки и визуализатор'],
    ['tracks', 'Все треки: поиск, сортировка и действия с выделенными'],
    ['playlist', 'Плейлист с обложкой и баннером'],
    ['lyrics', 'Синхронный текст песни'],
    ['eq', 'Эквалайзер на 15 полос и пресеты'],
    ['themes', 'Светлая тема и выбор оформления'],
    ['langs', 'Выбор языка: 38 настоящих и 6 шуточных'],
    ['mini', 'Мини-плеер у трея'],
  ];
  const PHONE = [
    ['home', 'Главная'], ['player', 'Плеер'], ['lyrics', 'Текст песни'], ['eq', 'Эквалайзер'],
    ['library', 'Медиатека'], ['playlists', 'Плейлисты'], ['themes', 'Темы'], ['langs', 'Языки'],
  ];
  const pcImg = (n) => `img/app/${n}.webp`;
  const thumbs = $('#pc-thumbs');
  const mainImg = $('#pc-main-img');
  const cap = $('#pc-caption');
  let current = 0;
  PC.forEach(([n, t], i) => {
    const b = document.createElement('button');
    b.type = 'button'; b.className = 'thumb';
    b.setAttribute('aria-current', String(i === 0));
    b.setAttribute('aria-label', t);
    const src = n === 'mini' ? pcImg(n) : `img/app/${n}-sm.webp`;
    b.innerHTML = `<img src="${src}" alt="" loading="lazy" width="800" height="500"><span>${t.split(':')[0]}</span>`;
    b.addEventListener('click', () => show(i));
    thumbs.appendChild(b);
  });
  function show(i) {
    if (i === current) return;
    current = i;
    const [n, t] = PC[i];
    $$('.thumb', thumbs).forEach((b, k) => b.setAttribute('aria-current', String(k === i)));
    const swap = () => { mainImg.src = pcImg(n); mainImg.alt = t; cap.textContent = t; };
    if (reduce) { swap(); return; }
    mainImg.style.opacity = '0';
    setTimeout(() => {
      swap();
      const done = () => { mainImg.style.opacity = '1'; };
      if (mainImg.complete) done(); else mainImg.addEventListener('load', done, { once: true });
    }, 200);
  }
  $('#pc-main').addEventListener('click', () => openLb(pcImg(PC[current][0]), PC[current][1]));

  const plist = $('#phone-list');
  PHONE.forEach(([n, t]) => {
    const f = document.createElement('figure');
    f.innerHTML = `<button type="button" aria-label="${t}: открыть крупно"><div class="phone"><img src="img/mobile/${n}.webp" alt="Playly на Android: ${t.toLowerCase()}" loading="lazy" width="540" height="1136"></div></button><figcaption>${t}</figcaption>`;
    $('button', f).addEventListener('click', () => openLb(`img/mobile/${n}.webp`, t));
    plist.appendChild(f);
  });

  /* вкладки */
  const tabs = $$('.tabs [role="tab"]');
  const pill = $('.tabs .pill');
  const placePill = () => {
    const t = tabs.find((x) => x.getAttribute('aria-selected') === 'true');
    if (!t) return;
    pill.style.width = t.offsetWidth + 'px';
    pill.style.transform = `translateX(${t.offsetLeft}px)`;
  };
  const select = (t) => {
    tabs.forEach((x) => {
      const on = x === t;
      x.setAttribute('aria-selected', String(on));
      x.tabIndex = on ? 0 : -1;
      document.getElementById(x.getAttribute('aria-controls')).hidden = !on;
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

  /* ---------- лайтбокс ---------- */
  const lb = $('#lightbox');
  const lbImg = $('#lightbox-img');
  const lbCap = $('#lightbox-cap');
  let lastFocus = null;
  function openLb(src, text) {
    lastFocus = document.activeElement;
    lbImg.src = src; lbImg.alt = text; lbCap.textContent = text;
    lb.hidden = false;
    requestAnimationFrame(() => lb.classList.add('is-open'));
    document.body.style.overflow = 'hidden';
    $('.close', lb).focus();
  }
  function closeLb() {
    lb.classList.remove('is-open');
    document.body.style.overflow = '';
    setTimeout(() => { lb.hidden = true; }, reduce ? 0 : 300);
    if (lastFocus) lastFocus.focus();
  }
  lb.addEventListener('click', (e) => { if (e.target === lb || e.target.closest('.close')) closeLb(); });
  addEventListener('keydown', (e) => {
    if (e.key === 'Escape') { if (!lb.hidden) closeLb(); setMenu(false); }
    if (e.key === 'Tab' && !lb.hidden) { e.preventDefault(); $('.close', lb).focus(); }
  });
})();
