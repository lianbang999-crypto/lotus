// 蓮友園地: what people chose to show of what they wrote to us, once we have read it, with our answer.
// Shared by the home page (a few wishes) and community.html (all of it, and the form).
(function () {
  'use strict';

  // The service; on this computer a preview may point it elsewhere with ?api=… (never on the real site).
  var local = location.hostname === 'localhost' || location.hostname === '127.0.0.1';
  var API = (local && new URLSearchParams(location.search).get('api')) || 'https://lotus-api.foyue.org';

  // This browser's own random id, so 我也想要 is one per browser. Kept here only; the service keeps it hashed.
  function clientId() {
    try {
      var id = localStorage.getItem('lotus.client');
      if (id) return id;
      var bytes = new Uint8Array(18);
      crypto.getRandomValues(bytes);
      id = btoa(String.fromCharCode.apply(null, bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
      localStorage.setItem('lotus.client', id);
      return id;
    } catch (e) {
      return '';
    }
  }

  var KIND = { wish: '許願', idea: '建議', bug: '問題', other: '其他' };
  var STATUS = { heard: '收到了', doing: '在做', done: '做好了', later: '暫時不做' };

  function day(ms) {
    var d = new Date(ms);
    return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
  }

  function el(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text != null) e.textContent = text;
    return e;
  }

  /** One post as a card: its kind, words, who and when, where it stands, our answer, and 我也想要. */
  function card(p) {
    var c = el('article', 'post');
    c.dataset.kind = p.kind;
    var head = el('div', 'post-head');
    head.appendChild(el('span', 'tag tag-' + p.kind, KIND[p.kind] || ''));
    if (p.status && STATUS[p.status]) {
      head.appendChild(el('span', 'state state-' + p.status,
        STATUS[p.status] + (p.status === 'done' && p.version ? ' · ' + p.version : '')));
    }
    c.appendChild(head);
    c.appendChild(el('p', 'post-text', p.text));
    if (p.reply) {
      var r = el('div', 'reply');
      r.appendChild(el('span', 'reply-who', '做蓮寶的人'));
      r.appendChild(el('p', null, p.reply));
      c.appendChild(r);
    }
    var foot = el('div', 'post-foot');
    foot.appendChild(el('span', 'post-meta', p.who + ' · ' + day(p.at)));
    var want = el('button', 'want');
    want.type = 'button';
    var label = p.kind === 'bug' ? '我也遇到' : '我也想要';
    function show(n, mine) {
      want.textContent = label + (n > 0 ? ' · ' + n : '');
      want.setAttribute('aria-pressed', mine ? 'true' : 'false');
      want.dataset.n = n;
    }
    show(p.wants || 0, p.mine);
    want.addEventListener('click', function () {
      var on = want.getAttribute('aria-pressed') !== 'true';
      var n = Number(want.dataset.n) + (on ? 1 : -1);
      show(Math.max(0, n), on);
      fetch(API + '/v1/community/want', {
        method: 'POST',
        headers: { 'content-type': 'application/json', 'x-lotus-client': clientId() },
        body: JSON.stringify({ id: p.id, on: on }),
      }).then(function (r) { return r.json().then(function (b) { return { ok: r.ok, b: b }; }); })
        .then(function (x) {
          if (x.ok) show(x.b.wants, x.b.mine);
          else show(Math.max(0, n + (on ? -1 : 1)), !on);
        })
        .catch(function () { show(Math.max(0, n + (on ? -1 : 1)), !on); });
    });
    foot.appendChild(want);
    c.appendChild(foot);
    return c;
  }

  function list(kind, sort, from) {
    var q = new URLSearchParams();
    if (kind) q.set('kind', kind);
    if (sort) q.set('sort', sort);
    if (from) q.set('from', String(from));
    return fetch(API + '/v1/community?' + q, { headers: { 'x-lotus-client': clientId() } })
      .then(function (r) { if (!r.ok) throw new Error(); return r.json(); });
  }

  /** The home page's few: the wishes most wanted; nothing at all while there are none or the service is away. */
  function preview(box) {
    list('wish', 'wanted', 0).then(function (b) {
      var items = (b.items || []).slice(0, 3);
      if (!items.length) return;
      items.forEach(function (p) { box.appendChild(card(p)); });
      box.hidden = false;
    }).catch(function () {});
  }

  /** community.html: chips for the kind, the order, a page at a time. */
  function board(root) {
    var box = root.querySelector('.posts');
    var more = root.querySelector('.more');
    var said = root.querySelector('.board-said');
    var kind = '';
    var sort = 'wanted';
    var next = 0;
    var asked = 0;

    function load(reset) {
      var mine = ++asked;
      if (reset) { box.textContent = ''; next = 0; }
      more.hidden = true;
      said.textContent = reset ? '讀取中…' : '';
      list(kind, sort, next).then(function (b) {
        if (mine !== asked) return;
        (b.items || []).forEach(function (p) { box.appendChild(card(p)); });
        next = b.next;
        more.hidden = next == null;
        said.textContent = box.children.length ? '' : '這裡還沒有。寫下第一條吧。';
      }).catch(function () {
        if (mine !== asked) return;
        said.textContent = '現在讀不到，稍後再來看看。';
      });
    }

    root.querySelectorAll('[data-kind]').forEach(function (b) {
      b.addEventListener('click', function () {
        kind = b.dataset.kind;
        root.querySelectorAll('[data-kind]').forEach(function (x) { x.setAttribute('aria-pressed', x === b ? 'true' : 'false'); });
        load(true);
      });
    });
    root.querySelectorAll('[data-sort]').forEach(function (b) {
      b.addEventListener('click', function () {
        sort = b.dataset.sort;
        root.querySelectorAll('[data-sort]').forEach(function (x) { x.setAttribute('aria-pressed', x === b ? 'true' : 'false'); });
        load(true);
      });
    });
    more.addEventListener('click', function () { load(false); });
    load(true);
  }

  /** The form: a bug stays with us unless its writer opens it; a wish or a thought is opened unless they close it. */
  function form(f) {
    var said = f.querySelector('.said');
    var open = f.querySelector('input[name="open"]');
    var touched = false;
    var hints = {
      wish: '想要蓮寶多一樣什麼',
      idea: '哪裡可以更好',
      bug: '哪裡不對？在哪一頁、做了什麼之後；手機型號也請寫上',
      other: '想說的話',
    };
    open.addEventListener('change', function () { touched = true; });
    f.addEventListener('change', function (e) {
      if (e.target.name !== 'kind') return;
      f.querySelector('.text-label').textContent = hints[e.target.value];
      if (!touched) open.checked = e.target.value !== 'bug';
    });
    f.addEventListener('submit', function (e) {
      e.preventDefault();
      var data = new FormData(f);
      var text = String(data.get('text') || '').trim();
      if (!text) { said.className = 'said bad'; said.textContent = '還沒有寫內容。'; return; }
      var button = f.querySelector('.send');
      button.disabled = true;
      said.className = 'said';
      said.textContent = '送出中…';
      fetch(API + '/v1/feedback', {
        method: 'POST',
        headers: { 'content-type': 'application/json', 'x-lotus-client': clientId() },
        body: JSON.stringify({ kind: data.get('kind'), text: text, contact: data.get('contact') || '', open: open.checked }),
      }).then(function (r) {
        return r.json().catch(function () { return {}; }).then(function (b) {
          if (!r.ok) throw new Error((b && b.error && b.error.message) || '');
        });
      }).then(function () {
        f.querySelector('textarea').value = '';
        said.textContent = open.checked
          ? '收到了，謝謝你。我們看過之後，會放到蓮友園地。'
          : '收到了，謝謝你告訴我們。';
      }).catch(function (err) {
        said.className = 'said bad';
        said.textContent = err.message || '沒有送出去，請稍後再試。';
      }).then(function () { button.disabled = false; });
    });
  }

  var p = document.querySelector('[data-community-preview]');
  if (p) preview(p);
  var b = document.querySelector('[data-community-board]');
  if (b) board(b);
  var f = document.querySelector('[data-community-form]');
  if (f) form(f);
})();
