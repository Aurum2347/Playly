/* Playly site: RU/EN switch. Russian lives in index.html, English below.
   API: window.PlaylyI18n = { lang, t(key), set(lang), on(cb) }. */
(function () {
  'use strict';

  var EN = {
    'meta.desc': "Playly is a free player for your own music on Windows, Linux and Android. No ads, no account, works offline.",
    'meta.og': "A free player for your own music. Windows, Linux and Android.",
    'skip': "Skip to content",
    'brand.aria': "Playly, back to top",
    'nav.aria': "Sections",
    'nav.features': "Features",
    'nav.demo': "Try it",
    'nav.gallery': "Screenshots",
    'nav.download': "Download",
    'nav.faq': "FAQ",
    'lang.aria': "Site language",
    'nav.cta': "Download",
    'menu': "Menu",

    'hero.l1': "Your music.",
    'hero.l2': "Your rules.",
    'hero.lead': "Playly is a free player for the music you keep on your own devices. Beautiful, fast and fully offline. No ads, no accounts, no subscriptions.",
    'hero.dl': "Download Playly",
    'hero.try': "Try it in your browser",
    'hero.m1': "Free",
    'hero.m2': "Works offline",
    'hero.m3': "Open source",
    'hero.alt1': "Playly on a computer: the Now Playing screen with cover art and a visualizer",
    'hero.alt2': "Playly on Android: the player screen",
    'chip.1': "44 languages",
    'chip.2': "15-band equalizer",
    'chip.3': "Streamer mode",
    'marq.video': "audio from video",

    'stats.aria': "Playly in numbers",
    'stats.1': "interface languages",
    'stats.2': "platforms",
    'stats.3': "equalizer bands",
    'stats.4': "ads and tracking",

    'demo.eyebrow': "Try it right here",
    'demo.title': "Hit play and play with the equalizer",
    'demo.text': "This is a tiny Playly right on the page. The equalizer, speed and mono really work.",
    'demo.now': "Now playing",
    'demo.seek': "Seek",
    'demo.prev': "Previous track",
    'demo.play': "Play",
    'demo.next': "Next track",
    'demo.queue': "Queue",
    'demo.eq': "Equalizer",
    'eq.flat': "Flat",
    'eq.bass': "Bass",
    'eq.vocal': "Vocal",
    'eq.treble': "Treble",
    'demo.speed': "Speed",
    'demo.mono': "Mono",
    'demo.note': "The music is composed live in your browser. The real Playly plays your own files.",

    'feat.eyebrow': "Features",
    'feat.title': "Everything for your music",
    'feat.text': "Add a folder with your tracks and Playly builds a library from it. Then just listen.",
    'f.lib.t': "Your whole library",
    'f.lib.p': "MP3, FLAC, M4A, AAC, OGG, Opus, WAV and AIFF. Rare formats and audio from videos play through FFmpeg, and the file itself stays untouched. Playlists with their own covers and banners, sorting, search and actions on many tracks at once.",
    'f.ly.1': "The words flow",
    'f.ly.2': "line by line",
    'f.ly.3': "right on the beat",
    'f.ly.4': "of your music",
    'f.ly.t': "Lyrics",
    'f.ly.p': "Synced LRC lyrics: the current line lights up in time with the music.",
    'f.eq.t': "15-band equalizer",
    'f.eq.p': "Ready-made presets and your own settings. Crossfade and smooth transitions between tracks.",
    'f.th.btn': "Switch the card theme",
    'f.th.hint': "Tap",
    'f.th.t': "Make it yours",
    'f.th.p': "Light and dark themes, your own accent color, a background image, GIF or video. Animated icons and 16 versions of the app icon.",
    'f.lang.t': "44 languages",
    'f.lang.p': "38 real ones, including Arabic, Persian and Hebrew with a mirrored interface, plus 6 joke ones: Pirate, LOLCAT, Morse code and Latin. On first launch Playly picks your system language.",
    'f.st.days': "days in a row",
    'f.st.t': "Profile and stats",
    'f.st.p': "Listening time, history, a daily streak and Discord Rich Presence.",
    'f.pk.t': "Tracks in a single file",
    'f.pk.p': "Select some tracks and Playly packs them into a .playly file along with covers and lyrics. Open it in Playly on another computer or on your phone.",
    'f.sp.t': "Queue, speed, mono",
    'f.sp.p': "Your own queue, speed from 0.1× to 5× without changing the pitch, mono or stereo. Unplug your headphones and the music pauses.",
    'f.mini.t': "Mini player",
    'f.mini.p': "A compact window to control your music without opening Playly.",
    'f.up.t': "No installer",
    'f.up.p': "On Windows it is a single file: just run it, or install it from the settings. It updates itself.",
    'f.eco.t': "Easy on older PCs",
    'f.eco.p': "Resource saver mode turns off heavy effects when your computer can't keep up.",

    'str.eyebrow': "Streamer mode",
    'str.title': "You see the player. Your viewers don't.",
    'str.text': "One button in the window's title bar hides Playly from OBS, Discord and screen recordings. Try it yourself.",
    'str.you': "Your screen",
    'str.viewer': "What viewers see",
    'str.toggle': "Streamer mode",

    'gal.eyebrow': "Screenshots",
    'gal.title': "See how it looks",
    'gal.text': "Click a screenshot to take a closer look.",
    'gal.tabs': "Playly version",
    'gal.pc': "Computer",
    'gal.phone': "Phone",
    'gal.open': "Open the screenshot full size",
    'gal.note': "The lyrics in the screenshots are made up.",

    'and.title': "Playly in your pocket",
    'and.lead': "A separate app built from scratch for Android 9 and newer. It doesn't even have internet permission.",
    'and.1': "<b>A library from your folders</b> on the phone, a widget and controls in the notification shade and on the lock screen.",
    'and.2': "<b>Synced lyrics</b> with a built-in editor.",
    'and.3': "<b>15-band equalizer</b> and smooth transitions between tracks.",
    'and.4': "<b>Sleep timer</b> with a gentle fade-out, and speed without changing the pitch.",
    'and.5': "<b>Playlists, tags, duplicates</b> and listening stats.",
    'and.6': "<b>Themes, wallpapers and particles</b>, your own accent color and the same 44 languages.",
    'and.dl': "Download APK",
    'mb9': "9 MB",

    'pr.eyebrow': "Privacy",
    'pr.title': "What's yours stays yours",
    'pr.1': "<b>No accounts.</b> Playly doesn't collect data and doesn't send anything anywhere.",
    'pr.2': "<b>Everything stays with you.</b> Your library, playlists, settings and profile live only on your device.",
    'pr.3': "<b>You barely need the internet.</b> On a computer it is only used to check for updates and for Discord Rich Presence. The Android version has no internet permission at all.",
    'pr.4': "<b>Open source.</b> Everything Playly does is out in the open on GitHub.",

    'dl.eyebrow': "Download",
    'dl.title': "Pick your platform",
    'dl.text': "Free, no sign-up. Current version: 2.1, released December 6, 2026.",
    'dl.win.req': "Windows 10 and 11, 64-bit. Run the file: Playly will offer to install itself, or you can just run it without installing.",
    'dl.exe': "Download .exe",
    'mb31': "31 MB",
    'dl.win.sub': "Updates itself.",
    'dl.and.req': "Android 9 and newer. Open the file on your phone and allow installs from this source.",
    'dl.apk': "Download .apk",
    'dl.and.sub': "Not on Google Play: new versions come out in GitHub releases.",
    'dl.lin.req': "x86_64. The AppImage runs on any distro with GTK3 and updates itself.",
    'mb165': "165 MB",
    'dl.lin.warn': 'The Linux version is brand new and may be unstable. Found a bug? Message me on <a href="https://t.me/aurums2347">Telegram</a>.',
    'dl.which': "Which file is for what",
    'dl.th1': "File",
    'dl.th2': "What it's for",
    'dl.t1': "Windows 10 and 11. Installs and updates itself.",
    'dl.t2': "Android 9 and newer.",
    'dl.t3': "Any Linux distro with GTK3. Make the file executable and run it. Updates itself.",
    'dl.t4': "Ubuntu 22.04+, Debian 12+. New versions are installed manually.",
    'dl.t5': "Fedora, openSUSE Tumbleweed. New versions are installed manually.",
    'dl.rel': "Release 2.1 page",
    'dl.all': "All versions",

    'pl.eyebrow': "What's next",
    'pl.title': "Future plans",
    'pl.text': "These are plans, not promises: some things may change or arrive later.",
    'pl.tag': "Planned",
    'pl.1t': "New themes",
    'pl.1p': "More looks for the player.",
    'pl.2t': "Downloads from services",
    'pl.2p': "From available music services, if you connect your own account.",
    'pl.3t': "Listening recaps",
    'pl.3p': "Beautiful weekly, monthly and yearly recaps you can share.",
    'pl.4t': "Sync",
    'pl.4p': "Playly on your computer and phone will work as one.",
    'pl.5t': "Live QR codes",
    'pl.5p': "Share tracks with animated QR codes.",
    'pl.6t': "Audiobooks",
    'pl.6p': "A separate section that remembers where you left off.",
    'pl.7t': "Auto subtitles",
    'pl.7p': "A track's lyrics will appear on their own, and you'll be able to search by them.",
    'pl.8t': "OBS integration",
    'pl.8p': "Playly and OBS will work together.",
    'pl.9t': "More visualizers",
    'pl.9p': "New visualizers for the advanced mode.",
    'pl.10t': "Interface builder",
    'pl.10p': "Build the player your way.",
    'pl.11t': "Custom tags",
    'pl.11p': "Label tracks with your own tags and find them by those tags.",
    'pl.maybe': "Maybe",
    'pl.12t': "Song requests",
    'pl.12p': "There may be a streamer integration so viewers can easily request music.",
    'pl.break': 'Playly will keep growing, though maybe after a long break. News is in the <a href="https://t.me/aurums2347">Telegram channel</a>.',

    'faq.eyebrow': "FAQ",
    'faq.title': "Frequently asked questions",
    'faq.1q': "How much does Playly cost?",
    'faq.1a': "Nothing. Playly is free, with no ads and no subscriptions.",
    'faq.2q': "Where do I get music?",
    'faq.2a': "Playly plays the files you already have: MP3, FLAC, M4A, AAC, OGG, Opus, WAV, AIFF and more. Point it to your music folder and your library is ready.",
    'faq.3q': "Do I need the internet?",
    'faq.3a': "No. On a computer the internet is only used to check for updates and for Discord Rich Presence. The Android version doesn't need it at all.",
    'faq.4q': "How do I update?",
    'faq.4a': "The Windows version and the Linux AppImage update themselves. The .deb and .rpm packages and the Android APK are updated manually from the releases page on GitHub.",
    'faq.5q': "How do I move tracks to my phone?",
    'faq.5a': "Select the tracks and save them to a .playly file. It includes the covers and lyrics too. Open the file in Playly on your phone or another computer.",
    'faq.6q': "Where is my data stored, and how do I delete it all?",
    'faq.6a': "Only on your device. On Windows it's the <code>%AppData%\\com.playly.player\\playly</code> folder, on Linux it's <code>~/.local/share/com.playly.player/playly</code>. Delete it and Playly starts from a clean slate.",

    'fin.title': "Play your music",
    'fin.text': "Download Playly and set up your library in a minute.",
    'fin.dl': "Download for free",
    'foot.aria': "Links",
    'foot.rel': "Releases",
    'lb.aria': "Screenshot",
    'lb.close': "Close"
  };

  var STORE = 'playly-lang';
  var SWAP_MS = 170;
  var END_MS = 350;

  var CIS_LANGS = ['ru', 'be', 'uk', 'kk', 'ky', 'tg', 'uz', 'tk', 'hy', 'az', 'mo', 'tt', 'ba', 'cv', 'sah', 'ce', 'os', 'ab'];
  var CIS_REGIONS = ['RU', 'BY', 'UA', 'KZ', 'KG', 'TJ', 'UZ', 'TM', 'AM', 'AZ', 'MD'];
  var CIS_ZONES = [
    'Europe/Moscow', 'Europe/Kaliningrad', 'Europe/Samara', 'Europe/Volgograd', 'Europe/Saratov',
    'Europe/Ulyanovsk', 'Europe/Astrakhan', 'Europe/Kirov', 'Europe/Simferopol', 'Europe/Minsk',
    'Europe/Kyiv', 'Europe/Kiev', 'Europe/Chisinau',
    'Asia/Yekaterinburg', 'Asia/Omsk', 'Asia/Novosibirsk', 'Asia/Barnaul', 'Asia/Tomsk',
    'Asia/Novokuznetsk', 'Asia/Krasnoyarsk', 'Asia/Irkutsk', 'Asia/Chita', 'Asia/Yakutsk',
    'Asia/Khandyga', 'Asia/Vladivostok', 'Asia/Ust-Nera', 'Asia/Magadan', 'Asia/Sakhalin',
    'Asia/Srednekolymsk', 'Asia/Kamchatka', 'Asia/Anadyr', 'Asia/Almaty', 'Asia/Qostanay',
    'Asia/Qyzylorda', 'Asia/Aqtobe', 'Asia/Aqtau', 'Asia/Atyrau', 'Asia/Oral', 'Asia/Bishkek',
    'Asia/Dushanbe', 'Asia/Tashkent', 'Asia/Samarkand', 'Asia/Ashgabat', 'Asia/Yerevan', 'Asia/Baku'
  ];

  function valid(l) { return l === 'ru' || l === 'en'; }

  /* "ru", "en-RU", "sr-Latn-RU", "uz_UZ": CIS by language subtag or by region subtag. */
  function isCisTag(tag) {
    if (!tag || typeof tag !== 'string') return false;
    var parts = tag.split(/[-_]/);
    if (CIS_LANGS.indexOf(parts[0].toLowerCase()) !== -1) return true;
    for (var i = 1; i < parts.length; i++) {
      if (/^[a-zA-Z]{2}$/.test(parts[i]) && CIS_REGIONS.indexOf(parts[i].toUpperCase()) !== -1) return true;
    }
    return false;
  }

  function readSaved() {
    try {
      var s = window.localStorage.getItem(STORE);
      return valid(s) ? s : null;
    } catch (e) { return null; }
  }

  function detect() {
    var saved = readSaved();
    if (saved) return saved;
    try {
      var nav = window.navigator || {};
      var list = (nav.languages && nav.languages.length) ? Array.prototype.slice.call(nav.languages) : [];
      var first = list[0] || nav.language || '';
      if (isCisTag(first)) return 'ru';
      if (!list.length && nav.language) list = [nav.language];
      var anyCis = false;
      for (var i = 0; i < list.length; i++) { if (isCisTag(list[i])) { anyCis = true; break; } }
      if (anyCis) {
        var tz = '';
        try { tz = Intl.DateTimeFormat().resolvedOptions().timeZone || ''; } catch (e) { tz = ''; }
        if (CIS_ZONES.indexOf(tz) !== -1) return 'ru';
      }
    } catch (e) { /* fall through */ }
    return 'en';
  }

  var root = document.documentElement;
  var lang = detect();
  var items = [];      // { el, attr, key, ru }
  var RU = {};         // key -> first Russian original (for t())
  var listeners = [];
  var ready = false;
  var swapTimer = 0;
  var endTimer = 0;

  root.lang = lang;

  function capture() {
    var specs = [
      ['data-i18n', 'html'],
      ['data-i18n-alt', 'alt'],
      ['data-i18n-aria', 'aria-label'],
      ['data-i18n-content', 'content']
    ];
    for (var s = 0; s < specs.length; s++) {
      var name = specs[s][0], attr = specs[s][1];
      var els = document.querySelectorAll('[' + name + ']');
      for (var i = 0; i < els.length; i++) {
        var el = els[i];
        var key = el.getAttribute(name);
        if (!key) continue;
        var ru = attr === 'html' ? el.innerHTML : (el.getAttribute(attr) || '');
        items.push({ el: el, attr: attr, key: key, ru: ru });
        if (!Object.prototype.hasOwnProperty.call(RU, key)) RU[key] = ru;
      }
    }
  }

  function textFor(item, l) {
    if (l === 'en' && Object.prototype.hasOwnProperty.call(EN, item.key)) return EN[item.key];
    return item.ru;
  }

  function applyTexts(l) {
    for (var i = 0; i < items.length; i++) {
      var it = items[i];
      var v = textFor(it, l);
      if (it.attr === 'html') {
        if (it.el.innerHTML !== v) it.el.innerHTML = v;
      } else if (it.el.getAttribute(it.attr) !== v) {
        it.el.setAttribute(it.attr, v);
      }
    }
    root.lang = l;
  }

  function updateButtons(l) {
    var btns = document.querySelectorAll('.lang-switch button[data-lang]');
    for (var i = 0; i < btns.length; i++) {
      btns[i].setAttribute('aria-pressed', btns[i].getAttribute('data-lang') === l ? 'true' : 'false');
    }
  }

  function placePills() {
    var sws = document.querySelectorAll('.lang-switch');
    for (var i = 0; i < sws.length; i++) {
      var pill = sws[i].querySelector('.lang-pill');
      var btn = sws[i].querySelector('button[data-lang="' + lang + '"]');
      if (!pill || !btn) continue;
      pill.style.width = btn.offsetWidth + 'px';
      pill.style.transform = 'translateX(' + btn.offsetLeft + 'px)';
    }
  }

  function notify() {
    for (var i = 0; i < listeners.length; i++) {
      try { listeners[i](lang); } catch (e) { if (window.console) console.error(e); }
    }
  }

  function reducedMotion() {
    try { return window.matchMedia('(prefers-reduced-motion: reduce)').matches; } catch (e) { return false; }
  }

  function set(l) {
    if (!valid(l)) return;
    if (!ready) { lang = l; root.lang = l; return; }
    if (l === lang && !swapTimer) { updateButtons(l); placePills(); return; }
    lang = l;
    updateButtons(l);
    placePills();
    clearTimeout(swapTimer);
    clearTimeout(endTimer);
    if (reducedMotion()) {
      swapTimer = 0;
      root.classList.remove('is-switching');
      applyTexts(l);
      notify();
      return;
    }
    root.classList.add('is-switching');
    swapTimer = setTimeout(function () {
      swapTimer = 0;
      applyTexts(lang);
      notify();
    }, SWAP_MS);
    endTimer = setTimeout(function () {
      root.classList.remove('is-switching');
    }, END_MS);
  }

  function onClick(e) {
    var t = e.target;
    var btn = t && t.closest ? t.closest('.lang-switch button[data-lang]') : null;
    if (!btn) return;
    var l = btn.getAttribute('data-lang');
    if (!valid(l)) return;
    try { window.localStorage.setItem(STORE, l); } catch (err) { /* private mode */ }
    set(l);
  }

  function init() {
    if (ready) return;
    capture();
    ready = true;
    applyTexts(lang);
    updateButtons(lang);
    placePills();
    document.addEventListener('click', onClick);
    window.addEventListener('resize', placePills);
    if (document.fonts && document.fonts.ready) document.fonts.ready.then(placePills, function () {});
    window.addEventListener('load', placePills);
    if (window.ResizeObserver) {
      var ro = new ResizeObserver(placePills);
      var sws = document.querySelectorAll('.lang-switch');
      for (var i = 0; i < sws.length; i++) ro.observe(sws[i]);
    }
    notify();
  }

  window.PlaylyI18n = {
    get lang() { return lang; },
    t: function (key) {
      var dictFirst = lang === 'en' ? EN : RU;
      var dictBack = lang === 'en' ? RU : EN;
      if (Object.prototype.hasOwnProperty.call(dictFirst, key)) return dictFirst[key];
      if (Object.prototype.hasOwnProperty.call(dictBack, key)) return dictBack[key];
      return key;
    },
    set: set,
    on: function (cb) {
      if (typeof cb !== 'function') return;
      listeners.push(cb);
      if (ready) { try { cb(lang); } catch (e) { if (window.console) console.error(e); } }
    }
  };

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
  else init();
})();
