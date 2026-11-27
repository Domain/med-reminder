/* 用药助手 · 提醒引擎
 * 核心规则：未确认的剂次不会消失，按"提醒 → 升级 → 再提醒"的节奏循环打扰，
 * 直到用户明确选择 已吃 / 推迟 / 跳过。
 */
window.Reminder = (function () {
  'use strict';

  var timer = null;
  var audio = null;
  var titleTimer = null;
  var baseTitle = document.title || '用药助手';
  var lastOpenKey = null;

  function settings() { return Store.state.settings; }

  /* ---------- 声音 ---------- */
  function ensureAudio() {
    if (audio) return audio;
    try {
      var Ctx = window.AudioContext || window.webkitAudioContext;
      if (Ctx) audio = new Ctx();
    } catch (e) { audio = null; }
    return audio;
  }
  function unlock() {
    var a = ensureAudio();
    if (a && a.state === 'suspended') { a.resume().catch(function () {}); }
  }
  document.addEventListener('pointerdown', unlock, { once: true });
  document.addEventListener('keydown', unlock, { once: true });

  function inQuiet() {
    var s = settings();
    if (!s.quiet) return false;
    var d = new Date();
    var cur = d.getHours() * 60 + d.getMinutes();
    var a1 = String(s.quietStart || '23:30').split(':').map(Number);
    var b1 = String(s.quietEnd || '07:00').split(':').map(Number);
    var a = (a1[0] || 0) * 60 + (a1[1] || 0);
    var b = (b1[0] || 0) * 60 + (b1[1] || 0);
    if (a === b) return false;
    return a < b ? (cur >= a && cur < b) : (cur >= a || cur < b);
  }

  function beep() {
    var s = settings();
    if (!s.sound || inQuiet()) return;
    var a = ensureAudio();
    if (!a) return;
    if (a.state === 'suspended') a.resume().catch(function () {});
    var t0 = a.currentTime + 0.02;
    [0, 0.45, 0.9].forEach(function (off, i) {
      var o = a.createOscillator();
      var g = a.createGain();
      o.type = 'sine';
      o.frequency.setValueAtTime(i === 2 ? 1046 : 880, t0 + off);
      g.gain.setValueAtTime(0.0001, t0 + off);
      g.gain.linearRampToValueAtTime(0.26, t0 + off + 0.03);
      g.gain.exponentialRampToValueAtTime(0.0001, t0 + off + 0.4);
      o.connect(g);
      g.connect(a.destination);
      o.start(t0 + off);
      o.stop(t0 + off + 0.45);
    });
  }

  function vibrate() {
    if (!settings().vibrate || inQuiet()) return;
    try { if (navigator.vibrate) navigator.vibrate([320, 160, 320, 160, 320]); } catch (e) {}
  }

  function systemNotify(dose) {
    if (!settings().notify) return;
    try {
      if (!('Notification' in window) || Notification.permission !== 'granted') return;
      var n = new Notification('该吃药了 · ' + dose.med.name, {
        body: dose.time + ' · ' + dose.med.doseAmount + dose.med.doseUnit + ' · ' + dose.med.food,
        tag: 'med-' + dose.key,
        requireInteraction: true
      });
      n.onclick = function () { try { window.focus(); } catch (e) {} };
    } catch (e) {}
  }

  /* ---------- 节奏 ---------- */
  function intervalFor(dose) {
    var s = settings();
    var base = Math.max(1, Number(s.nagMin) || 5) * 60000;
    var overdue = Date.now() - dose.at.getTime();
    if (s.escalate) {
      if (overdue > 60 * 60000) base = Math.min(base, 2 * 60000);
      else if (overdue > 15 * 60000) base = Math.min(base, 3 * 60000);
    }
    if (inQuiet()) base = base * 4;
    return base;
  }

  function flashTitle(name) {
    stopTitle();
    var on = false;
    titleTimer = setInterval(function () {
      on = !on;
      document.title = on ? '● 该吃药了 · ' + name : baseTitle;
    }, 800);
  }
  function stopTitle() {
    if (titleTimer) { clearInterval(titleTimer); titleTimer = null; }
    document.title = baseTitle;
  }

  /* ---------- 主循环 ---------- */
  function tick(force) {
    if (window.UI && UI.isNagOpen()) {
      UI.tickNag();
      return;
    }
    stopTitle();
    var pending = Store.pendingDoses(Date.now());
    if (!pending.length) return;
    var target = pending[0];
    var meta = Store.nagMetaFor(target.key);
    if (!force && Date.now() - (meta.last || 0) < intervalFor(target)) return;
    show(target);
  }

  function show(dose) {
    var meta = Store.markNagged(dose.key);
    lastOpenKey = dose.key;
    beep();
    vibrate();
    systemNotify(dose);
    if (window.UI) {
      UI.openNag(dose, meta);
      flashTitle(dose.med.name);
    }
  }

  function start() {
    if (timer) clearInterval(timer);
    timer = setInterval(tick, 1000);
    setTimeout(tick, 600);
    document.addEventListener('visibilitychange', function () {
      if (!document.hidden) setTimeout(tick, 300);
    });
    window.addEventListener('focus', function () { setTimeout(tick, 300); });
  }

  /* 立即补一轮提醒（用户点"立即处理"） */
  function nagNow() {
    var pending = Store.pendingDoses(Date.now());
    if (!pending.length) return false;
    show(pending[0]);
    return true;
  }

  /* 演示：拿当前第一个待服剂次，或造一个 */
  function test() {
    var pending = Store.pendingDoses(Date.now());
    if (pending.length) { show(pending[0]); return true; }
    var dose = Store.nextDose() || null;
    if (!dose) {
      var meds = Store.getMeds();
      if (!meds.length) return false;
      var now = new Date();
      dose = {
        med: meds[0], medId: meds[0].id, dateStr: Store.todayStr(),
        time: Store.hm(new Date(now.getTime() - 12 * 60000)),
        key: meds[0].id + '|demo|' + Date.now(),
        at: new Date(now.getTime() - 12 * 60000)
      };
    }
    show(dose);
    return true;
  }

  function closed() { stopTitle(); lastOpenKey = null; }

  return {
    start: start, tick: tick, nagNow: nagNow, test: test, closed: closed,
    stopTitle: stopTitle, unlock: unlock,
    inQuiet: inQuiet,
    intervalFor: intervalFor
  };
})();
