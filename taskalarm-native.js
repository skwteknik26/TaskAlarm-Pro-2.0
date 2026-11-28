/* TaskAlarm Pro – jembatan native: suara + alarm layar penuh.
   Tidak mengubah index.html; disisipkan otomatis oleh workflow. */
(function () {
  'use strict';
  var P = function () { return (window.Capacitor && window.Capacitor.Plugins) || {}; };
  var say = function (m) { try { if (typeof window.toast === 'function') window.toast(m); } catch (e) {} };

  /* ---------- 1. Pengenalan suara native (menggantikan SpeechRecognition web yang tidak jalan di Android WebView) ---------- */
  function installVoiceShim() {
    var V = P().VoiceInput;
    if (!V) return;
    function Rec() { this.lang = 'id-ID'; }
    Rec.prototype.start = function () {
      var me = this;
      V.listen({ lang: me.lang || 'id-ID' }).then(function (r) {
        var res = [[{ transcript: (r && r.text) || '', confidence: 1 }]];
        res[0].isFinal = true;
        if (me.onresult) me.onresult({ results: res, resultIndex: 0 });
        if (me.onend) me.onend();
      }).catch(function () {
        if (me.onerror) me.onerror({ error: 'no-speech' });
        if (me.onend) me.onend();
      });
    };
    Rec.prototype.stop = Rec.prototype.abort = function () {};
    window.SpeechRecognition = window.webkitSpeechRecognition = Rec;
  }

  function listenText(cb) {
    var V = P().VoiceInput;
    if (V) {
      V.listen({ lang: 'id-ID' }).then(function (r) { if (r && r.text) cb(r.text); })
        .catch(function () { say('Input suara dibatalkan / tidak tersedia'); });
      return;
    }
    var R = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!R) return say('Input suara tidak didukung di perangkat ini');
    var r = new R(); r.lang = 'id-ID';
    r.onresult = function (e) { cb(e.results[0][0].transcript); };
    r.onerror = function () { say('Gagal mendengar suara'); };
    r.start();
  }

  /* ---------- 2. Tombol 🎤 di kolom judul, deskripsi, catatan ---------- */
  var SEL = '#f_title,#f_desc,#f_note,textarea[placeholder*="atatan"],input[placeholder*="atatan"]';
  function addMics() {
    var els = document.querySelectorAll(SEL);
    for (var i = 0; i < els.length; i++) {
      (function (el) {
        if (el.dataset.vm) return;
        el.dataset.vm = '1';
        var par = el.parentElement;
        if (!par || par.querySelector('[data-vmic]')) return;
        var wrap = document.createElement('div');
        wrap.style.cssText = 'position:relative;width:100%';
        par.insertBefore(wrap, el);
        wrap.appendChild(el);
        el.style.paddingRight = '54px';
        el.style.boxSizing = 'border-box';
        var b = document.createElement('button');
        b.type = 'button'; b.setAttribute('data-vmic', '1');
        b.textContent = '🎤'; b.title = 'Isi dengan suara';
        var isTa = el.tagName === 'TEXTAREA';
        b.style.cssText = 'position:absolute;right:8px;' + (isTa ? 'top:8px' : 'top:50%;transform:translateY(-50%)') +
          ';width:40px;height:40px;border:none;border-radius:50%;background:#e0e7ff;font-size:19px;line-height:1;cursor:pointer;padding:0';
        b.addEventListener('click', function (ev) {
          ev.preventDefault(); ev.stopPropagation();
          listenText(function (t) {
            el.value = (el.value ? el.value + ' ' : '') + t;
            el.dispatchEvent(new Event('input', { bubbles: true }));
            el.dispatchEvent(new Event('change', { bubbles: true }));
          });
        });
        wrap.appendChild(b);
      })(els[i]);
    }
  }
  var pending = false;
  function watch() {
    new MutationObserver(function () {
      if (pending) return; pending = true;
      (window.requestAnimationFrame || setTimeout)(function () { pending = false; addMics(); });
    }).observe(document.body, { childList: true, subtree: true });
    addMics();
  }

  /* ---------- 3. Alarm layar penuh: arahkan LocalNotifications.schedule/cancel ke NativeAlarm ---------- */
  var FILES = { lonceng: 'tone_lonceng.wav', digital: 'tone_digital.wav', lembut: 'tone_lembut.wav', sirene: 'tone_sirene.wav' };
  function installAlarmBridge() {
    var plugins = P(), NA = plugins.NativeAlarm, LN = plugins.LocalNotifications;
    if (!NA || !LN || LN.__bridged) return;
    var wrapper = new Proxy(LN, {
      get: function (t, k) {
        if (k === '__bridged') return true;
        if (k === 'then') return undefined;
        if (k === 'schedule') return function (opts) {
          var list = (opts && opts.notifications) || [];
          return Promise.all(list.map(function (n) {
            var s = n.schedule || {}, at = s.at ? new Date(s.at).getTime() : 0;
            if (!at) return Promise.resolve();
            var m = /^alarm_([a-z]+)_(v|q)$/.exec(n.channelId || '');
            return NA.schedule({
              id: n.id, title: n.title || 'Pengingat', body: n.body || '', at: at,
              sound: m ? (FILES[m[1]] || '') : '', vib: m ? m[2] === 'v' : true,
              repeat: s.every || '', dur: 60
            });
          })).then(function () { return { notifications: list.map(function (n) { return { id: n.id }; }) }; });
        };
        if (k === 'cancel') return function (opts) {
          var list = (opts && opts.notifications) || [];
          return Promise.all(list.map(function (n) { return NA.cancel({ id: n.id }); }));
        };
        var v = t[k];
        return typeof v === 'function' ? v.bind(t) : v;
      }
    });
    plugins.LocalNotifications = wrapper;
  }

  /* ---------- 4. Minta izin "tampil di atas aplikasi lain" (maks 1x / 24 jam sampai diberikan) ---------- */
  function askAccess() {
    var NA = P().NativeAlarm; if (!NA) return;
    try {
      var last = +localStorage.getItem('na_ask_ts') || 0;
      if (Date.now() - last < 864e5) return;
      localStorage.setItem('na_ask_ts', String(Date.now()));
    } catch (e) {}
    setTimeout(function () { NA.ensureAccess({ force: false }).catch(function () {}); }, 1500);
  }

  function init() { installVoiceShim(); installAlarmBridge(); watch(); askAccess(); }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init); else init();
  window.TaskAlarmNative = { listenText: listenText };
})();
