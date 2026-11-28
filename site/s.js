// lotus.foyue.org/s: what a poster's QR code or a shared link leads to (docs/SHARE.md). ?a=<article>&p=<paragraph>
// reads the article with that paragraph lit; ?b=<book> its contents; ?l=<series>&r=<recording> the recordings, to
// listen to here. The words come from texts/ (site/texts.mjs, the corpus the app carries) and are set with textContent
// only. Under it, 在蓮寶裡打開 hands the same thing to the app, and 下載蓮寶 leads to the home page's download.
// Nothing about who shared it is in the link, and nothing is kept about who opens it.

(() => {
  const ID = /^[A-Za-z0-9._-]{1,80}$/;
  const q = new URLSearchParams(location.search);
  const id = (k) => { const v = q.get(k); return v && ID.test(v) ? v : null; };
  const num = (k) => { const v = q.get(k); return v != null && /^\d{1,6}$/.test(v) ? Number(v) : null; };
  const article = id('a');
  const book = article ? null : id('b');
  const series = article || book ? null : id('l');
  const para = num('p');
  const rec = num('r');

  const main = document.getElementById('main');
  const h = (tag, attrs, ...kids) => {
    const e = document.createElement(tag);
    for (const [k, v] of Object.entries(attrs || {})) {
      if (v == null || v === false) continue;
      if (k === 'class') e.className = v;
      else if (k.startsWith('on')) e.addEventListener(k.slice(2), v);
      else e.setAttribute(k, v === true ? '' : v);
    }
    for (const kid of kids.flat()) if (kid != null) e.append(typeof kid === 'string' ? document.createTextNode(kid) : kid);
    return e;
  };
  const show = (...nodes) => { main.replaceChildren(...nodes); };
  // ./s on the site (Cloudflare serves s.html there); ./s.html where a plain file server shows it.
  const self = location.pathname.endsWith('.html') ? './s.html?' : './s?';
  const link = (params) => self + new URLSearchParams(params).toString();

  // Which way out there is: an app's own browser opens no app and downloads nothing, iPhone has no 蓮寶 yet.
  const ua = navigator.userAgent;
  const inApp = [[/MicroMessenger/i, '微信'], [/\bQQ\//i, 'QQ'], [/Weibo/i, '微博'], [/aweme|Douyin/i, '抖音'], [/xhsdiscover|XiaoHongShu/i, '小紅書']]
    .find(([re]) => re.test(ua));
  const android = /Android/i.test(ua);
  // An iPad says it is a Mac; one with a touch screen is not.
  const ios = !android && (/iPhone|iPad|iPod/i.test(ua) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1));
  const from = inApp ? 'poster-' + { 微信: 'wechat', QQ: 'qq', 微博: 'weibo', 抖音: 'douyin', 小紅書: 'xiaohongshu' }[inApp[1]] : 'poster';
  const download = './?from=' + from + '#download';
  document.querySelectorAll('a.get').forEach((a) => { a.href = download; });
  document.querySelector('.brand').href = './?from=' + from;

  const what = article ? { a: article, ...(para != null ? { p: para } : {}) }
    : book ? { b: book }
    : series ? { l: series, ...(rec != null ? { r: rec } : {}) } : null;
  const open = document.querySelector('.share-open');
  if (inApp) {
    const note = document.querySelector('.share-inapp');
    note.textContent = `在${inApp[1]}裡打不開蓮寶，也下載不了：點右上角的「···」，選「在瀏覽器打開」。`;
    note.hidden = false;
  } else if (ios) {
    document.querySelector('.share-ios').hidden = false;
  } else if (what) {
    const appQuery = new URLSearchParams(what).toString();
    // Chrome and most Android browsers take an intent: the app if it is there, otherwise the download.
    open.href = android
      ? `intent://s?${appQuery}#Intent;scheme=lotus;package=org.foyue.lotus;S.browser_fallback_url=${encodeURIComponent(new URL(download, location.href).href)};end`
      : `lotus://s?${appQuery}`;
    open.hidden = false;
  }

  const getJson = (url) => fetch(url).then((r) => { if (!r.ok) throw new Error(String(r.status)); return r.json(); });
  const nothing = (words) => show(h('div', { class: 'share-none' }, h('h1', {}, '蓮寶'), h('p', {}, words)));

  if (article) readArticle();
  else if (book) readBook();
  else if (series) listen();
  else location.replace('./?from=' + from);

  // ── An article ─────────────────────────────────────────────────────────────
  async function readArticle() {
    let t;
    try { t = await getJson(`texts/a/${article}.json`); } catch (e) {
      return nothing('這一篇在這裡沒有找到。在蓮寶的「閱讀」裡，下載它所在的書就能讀。');
    }
    document.title = `${t.title} · ${t.book.title} · 蓮寶`;
    const hasTrans = t.trans && t.paras.some((p) => p[2]);
    let mode = 'orig';
    const text = h('article', { class: 'share-text' });
    const subs = new Map(t.subs.map(([i, title]) => [i, title]));
    const draw = () => {
      const kids = [];
      t.paras.forEach(([kind, orig, trans], i) => {
        if (subs.has(i)) kids.push(h('h2', { class: 'share-sub' }, subs.get(i)));
        const lit = i === para ? ' lit' : '';
        const one = (words, extra = '') => {
          if (!words) return null;
          if (kind === 'heading') return h('h3', { class: 'p-heading' + extra }, words);
          return h('p', { class: `p-${kind}${extra}` }, words);
        };
        const shown = mode === 'trans' ? one(trans || orig) : one(orig);
        const beside = mode === 'pair' && trans ? one(trans, ' trans') : null;
        kids.push(h('div', { class: 'para' + lit, id: `p-${i}` }, shown, beside));
      });
      text.replaceChildren(...kids);
    };
    draw();
    const modes = hasTrans ? h('div', { class: 'share-modes', role: 'group', 'aria-label': '怎麼看' },
      [['orig', '原文'], ['pair', '對照'], ['trans', '白話']].map(([m, words]) => h('button', {
        type: 'button', 'aria-pressed': String(m === mode),
        onclick: (e) => {
          mode = m;
          e.currentTarget.parentElement.querySelectorAll('button').forEach((b) => b.setAttribute('aria-pressed', String(b === e.currentTarget)));
          draw();
        },
      }, words))) : null;
    const where = [t.book.set, t.book.title].filter(Boolean).join(' · ');
    const turn = h('nav', { class: 'share-turn', 'aria-label': '前後篇' },
      t.prev ? h('a', { href: link({ a: t.prev[0] }), rel: 'prev' }, '‹ ' + t.prev[1]) : h('span'),
      t.next ? h('a', { href: link({ a: t.next[0] }), rel: 'next' }, t.next[1] + ' ›') : h('span'));
    show(
      h('a', { class: 'share-where', href: link({ b: t.book.id }) }, where),
      h('h1', { class: 'share-title' }, t.title),
      modes,
      text,
      turn,
    );
    // The shared paragraph at the top, under the bar (its scroll-margin), however long it is.
    if (para != null) document.getElementById(`p-${para}`)?.scrollIntoView({ block: 'start', behavior: 'instant' });
  }

  // ── A book's contents ──────────────────────────────────────────────────────
  async function readBook() {
    let b;
    try { b = await getJson(`texts/b/${book}.json`); } catch (e) {
      return nothing('這部書在這裡沒有找到。在蓮寶的「閱讀」裡，可以從「下載經書」下載。');
    }
    document.title = `${b.title} · 蓮寶`;
    const list = h('ol', { class: 'share-contents' });
    let part = null;
    for (const [aid, p, , title] of b.contents) {
      if (p && p !== part && p !== title) list.append(h('li', { class: 'part' }, p));
      part = p;
      list.append(h('li', {}, h('a', { href: link({ a: aid }) }, title)));
    }
    show(
      b.set ? h('p', { class: 'share-where' }, b.set) : null,
      h('h1', { class: 'share-title' }, b.title),
      b.subtitle ? h('p', { class: 'share-subtitle' }, b.subtitle) : null,
      h('p', { class: 'share-count' }, `共 ${b.contents.length} 篇`),
      list,
    );
  }

  // ── A series of 聽 ─────────────────────────────────────────────────────────
  async function listen() {
    if (series === 'live') {
      document.title = '晝夜六時 · 蓮寶';
      return show(h('div', { class: 'share-none' }, h('h1', {}, '晝夜六時'),
        h('p', {}, '照晝夜六時排好的講經、開示和佛號，在蓮寶的「聽」裡，打開就在播。')));
    }
    let all;
    try {
      // foyue.org's catalog, passed on by the service, as foyue.org sends no CORS headers.
      const c = await getJson('https://lotus-api.foyue.org/v1/listen/catalog');
      all = Array.isArray(c.series) ? c.series : [];
    } catch (e) {
      return nothing('錄音的目錄沒有取到，請稍後再試；在蓮寶的「聽」裡也能聽。');
    }
    const s = all.find((x) => x.id === series);
    if (!s || !s.bucket || !Array.isArray(s.episodes)) return nothing('這個系列在這裡沒有找到。');
    document.title = `${s.title} · 蓮寶`;
    const audio = h('audio', { controls: true, preload: 'none', class: 'share-audio' });
    const now = h('p', { class: 'share-now' }, '點一集就開始聽');
    const url = (key) => 'https://foyue.org/audio/' + encodeURIComponent(s.bucket) + '/' + String(key).split('/').map(encodeURIComponent).join('/');
    const rows = s.episodes.map((ep, i) => h('li', { class: i === rec ? 'lit' : null },
      h('button', {
        type: 'button',
        onclick: () => {
          rows.forEach((r) => r.classList.toggle('lit', r === rows[i]));
          now.textContent = ep.title;
          audio.src = url(ep.key);
          audio.play().catch(() => {});
        },
      }, ep.title, ep.dur ? h('span', { class: 'len' }, Math.round(ep.dur / 60) + ' 分鐘') : null)));
    show(
      h('p', { class: 'share-where' }, s.cat || '聽'),
      h('h1', { class: 'share-title' }, s.title),
      h('p', { class: 'share-count' }, `${s.episodes.length} 集`),
      h('div', { class: 'share-player' }, now, audio),
      h('ol', { class: 'share-episodes' }, rows),
    );
    if (rec != null && rows[rec]) {
      now.textContent = s.episodes[rec].title;
      audio.src = url(s.episodes[rec].key);
      rows[rec].scrollIntoView({ block: 'center', behavior: 'instant' });
    }
  }
})();
