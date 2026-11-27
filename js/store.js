/* 用药助手 · 数据层
 * 负责：药品档案、提醒方案、打卡记录、库存与效期、统计、持久化
 */
window.Store = (function () {
  'use strict';

  var KEY = 'medapp.v2';
  var WEEK = ['日', '一', '二', '三', '四', '五', '六'];

  var DEFAULTS = {
    nagMin: 5,
    escalate: true,
    sound: true,
    vibrate: true,
    notify: false,
    quiet: false,
    quietStart: '23:30',
    quietEnd: '07:00',
    catchupHours: 12,
    theme: 'dark',
    bigText: false
  };

  /* ---------- 基础工具 ---------- */
  function pad2(n) { return String(n).padStart(2, '0'); }
  function ymd(d) { return d.getFullYear() + '-' + pad2(d.getMonth() + 1) + '-' + pad2(d.getDate()); }
  function parseYmd(s) {
    var p = String(s).split('-').map(Number);
    return new Date(p[0] || 1970, (p[1] || 1) - 1, p[2] || 1);
  }
  function addDays(s, n) { var d = parseYmd(s); d.setDate(d.getDate() + n); return ymd(d); }
  function atTime(dateStr, hhmm) {
    var d = parseYmd(dateStr);
    var p = String(hhmm || '00:00').split(':').map(Number);
    d.setHours(p[0] || 0, p[1] || 0, 0, 0);
    return d;
  }
  function hm(d) { return pad2(d.getHours()) + ':' + pad2(d.getMinutes()); }
  function diffDays(a, b) {
    return Math.round((atTime(b, '00:00').getTime() - atTime(a, '00:00').getTime()) / 86400000);
  }
  function uid() { return Math.random().toString(36).slice(2, 8) + Date.now().toString(36).slice(-4); }
  function round1(n) { return Math.round(Number(n) * 10) / 10; }
  function num(v, d) { var n = Number(v); return isFinite(n) ? n : d; }

  /* ---------- 状态 ---------- */
  var state = null;
  var subs = [];
  var storageOk = true;

  function blank() {
    return {
      meds: [], logs: [], purchases: [], snoozes: {}, nagMeta: {},
      settings: Object.assign({}, DEFAULTS), meta: { ver: 2 }
    };
  }

  function normalize(s) {
    var st = Object.assign(blank(), s || {});
    st.settings = Object.assign({}, DEFAULTS, (s && s.settings) || {});
    st.meds = (st.meds || []).map(function (m) {
      return Object.assign({
        name: '', form: '片剂', strength: '', purpose: '',
        doseAmount: 1, doseUnit: '片', stock: 0, lowStock: 6,
        expiry: '', food: '饭后', color: '#4C9AFF', notes: '',
        schedule: { type: 'daily', times: ['08:00'], weekdays: [0, 1, 2, 3, 4, 5, 6], intervalDays: 2, everyHours: 8, startTime: '08:00' },
        startDate: '', endDate: '', archived: false, createdAt: Date.now()
      }, m);
    });
    st.logs = st.logs || [];
    st.purchases = st.purchases || [];
    st.snoozes = st.snoozes || {};
    st.nagMeta = st.nagMeta || {};
    return st;
  }

  function load() {
    try {
      var raw = localStorage.getItem(KEY);
      if (!raw) return null;
      return normalize(JSON.parse(raw));
    } catch (e) { storageOk = false; return null; }
  }

  function save() {
    try { localStorage.setItem(KEY, JSON.stringify(state)); }
    catch (e) { storageOk = false; }
  }

  function emit() {
    save();
    subs.forEach(function (f) { try { f(); } catch (e) { console.error(e); } });
  }

  /* ---------- 演示数据 ---------- */
  function seedMeds() {
    var t = ymd(new Date());
    return [
      {
        id: 'm1', name: '二甲双胍缓释片', form: '片剂', strength: '0.5g', purpose: '控制血糖',
        doseAmount: 1, doseUnit: '片', stock: 14, lowStock: 6, expiry: addDays(t, 210),
        food: '随餐', color: '#4C9AFF', notes: '整片吞服，不要掰开或咀嚼',
        schedule: { type: 'daily', times: ['08:00', '20:00'] },
        startDate: addDays(t, -42), endDate: ''
      },
      {
        id: 'm2', name: '阿托伐他汀钙片', form: '片剂', strength: '20mg', purpose: '降血脂',
        doseAmount: 1, doseUnit: '片', stock: 3, lowStock: 6, expiry: addDays(t, 21),
        food: '睡前', color: '#B98CFF', notes: '避免与葡萄柚汁同服',
        schedule: { type: 'daily', times: ['21:30'] },
        startDate: addDays(t, -96), endDate: ''
      },
      {
        id: 'm3', name: '碳酸钙D3片', form: '片剂', strength: '600mg', purpose: '补钙',
        doseAmount: 1, doseUnit: '片', stock: 56, lowStock: 10, expiry: addDays(t, 400),
        food: '饭后', color: '#3DDC97', notes: '',
        schedule: { type: 'daily', times: ['12:30'] },
        startDate: addDays(t, -20), endDate: ''
      },
      {
        id: 'm4', name: '布洛芬缓释胶囊', form: '胶囊', strength: '0.3g', purpose: '头痛时服用',
        doseAmount: 1, doseUnit: '粒', stock: 8, lowStock: 4, expiry: addDays(t, 300),
        food: '饭后', color: '#FFB020', notes: '按需服用，24 小时内不超过 2 粒',
        schedule: { type: 'prn', times: [] },
        startDate: addDays(t, -200), endDate: ''
      }
    ];
  }

  function seedLogs() {
    var t = ymd(new Date());
    var logs = [];
    function mk(medId, d, time, status, offsetMin, source) {
      var at = atTime(d, time);
      var taken = new Date(at.getTime() + (offsetMin || 0) * 60000);
      logs.push({
        id: uid(), medId: medId, key: medId + '|' + d + '|' + time,
        plannedAt: at.toISOString(),
        takenAt: status === 'taken' ? taken.toISOString() : null,
        status: status, amount: status === 'taken' ? 1 : 0,
        source: source || 'app', note: ''
      });
    }
    // 今天较早的剂次：让演示数据更贴近"晚上只剩一顿没吃"的真实状态
    var hour = new Date().getHours();
    if (hour >= 9) mk('m1', t, '08:00', 'taken', 7);
    if (hour >= 14) mk('m3', t, '12:30', 'taken', 4);

    for (var i = 8; i >= 1; i--) {
      var d = addDays(t, -i);
      if (i !== 5) mk('m1', d, '08:00', 'taken', 4 + (i % 5) * 3);
      mk('m1', d, '20:00', i === 3 ? 'skipped' : 'taken', 6 + (i % 4) * 4);
      mk('m3', d, '12:30', 'taken', 2 + (i % 3) * 5);
      if (i !== 2) mk('m2', d, '21:30', 'taken', 12 + (i % 6) * 3);
      if (i === 4) mk('m4', d, '15:20', 'taken', 0, 'manual');
    }
    return logs;
  }

  function seedState() {
    var s = blank();
    s.meds = seedMeds();
    s.logs = seedLogs();
    s.meta.seededAt = Date.now();
    return s;
  }

  /* ---------- 读取 ---------- */
  function getMeds(includeArchived) {
    return state.meds.filter(function (m) { return includeArchived || !m.archived; });
  }
  function getMed(id) {
    for (var i = 0; i < state.meds.length; i++) if (state.meds[i].id === id) return state.meds[i];
    return null;
  }
  function todayStr() { return ymd(new Date()); }

  /* ---------- 排程：某天的所有剂次 ---------- */
  function dosesForDate(med, dateStr) {
    var out = [];
    if (!med || med.archived) return out;
    if (med.startDate && dateStr < med.startDate) return out;
    if (med.endDate && dateStr > med.endDate) return out;

    var s = med.schedule || { type: 'daily', times: [] };
    var times = (s.times || []).slice();

    function push(time) {
      out.push({
        med: med, medId: med.id, dateStr: dateStr, time: time,
        key: med.id + '|' + dateStr + '|' + time,
        at: atTime(dateStr, time)
      });
    }

    if (s.type === 'prn') return out;
    if (s.type === 'daily') {
      times.forEach(push);
    } else if (s.type === 'weekly') {
      var dow = parseYmd(dateStr).getDay();
      if ((s.weekdays || []).indexOf(dow) >= 0) times.forEach(push);
    } else if (s.type === 'interval') {
      var base = med.startDate || dateStr;
      var n = diffDays(base, dateStr);
      var iv = Math.max(1, num(s.intervalDays, 2));
      if (n >= 0 && n % iv === 0) times.forEach(push);
    } else if (s.type === 'hourly') {
      var anchor = atTime(med.startDate || dateStr, s.startTime || '08:00');
      var step = Math.max(1, num(s.everyHours, 8)) * 3600000;
      var dayStart = atTime(dateStr, '00:00').getTime();
      var dayEnd = dayStart + 86399999;
      var k = Math.ceil((dayStart - anchor.getTime()) / step);
      if (k < 0) k = 0;
      var guard = 0;
      for (var tt = anchor.getTime() + k * step; tt <= dayEnd && guard < 200; tt += step, guard++) {
        if (tt < dayStart) continue;
        push(hm(new Date(tt)));
      }
    }
    out.sort(function (a, b) { return a.at - b.at; });
    return out;
  }

  function dosesFor(dateStr) {
    var out = [];
    state.meds.forEach(function (m) {
      dosesForDate(m, dateStr).forEach(function (d) { out.push(d); });
    });
    out.sort(function (a, b) { return a.at - b.at; });
    return out;
  }

  /* ---------- 记录与状态 ---------- */
  function logFor(key) {
    for (var i = state.logs.length - 1; i >= 0; i--) if (state.logs[i].key === key) return state.logs[i];
    return null;
  }

  function statusOf(dose, now) {
    var lg = logFor(dose.key);
    if (lg) return lg.status === 'taken' ? 'taken' : 'skipped';
    now = now || Date.now();
    var at = dose.at.getTime();
    if (at > now) return 'upcoming';
    var win = Math.max(1, num(state.settings.catchupHours, 12)) * 3600000;
    if (now - at <= win) return 'pending';
    return 'missed';
  }

  function snoozeUntil(key) { return state.snoozes[key] || 0; }

  function pendingDoses(now) {
    now = now || Date.now();
    var t = ymd(new Date(now));
    var dates = [addDays(t, -1), t];
    var out = [];
    dates.forEach(function (ds) {
      dosesFor(ds).forEach(function (d) {
        if (statusOf(d, now) !== 'pending') return;
        if (snoozeUntil(d.key) > now) return;
        out.push(d);
      });
    });
    out.sort(function (a, b) { return a.at - b.at; });
    return out;
  }

  function doseByKey(key) {
    var p = String(key).split('|');
    if (p.length !== 3) return null;
    var med = getMed(p[0]);
    if (!med) return null;
    return { med: med, medId: med.id, dateStr: p[1], time: p[2], key: key, at: atTime(p[1], p[2]) };
  }

  function nextDose(now) {
    now = now || Date.now();
    var t = ymd(new Date(now));
    var list = dosesFor(t).filter(function (d) {
      var s = statusOf(d, now);
      return s === 'upcoming' || s === 'pending';
    });
    return list[0] || null;
  }

  /* ---------- 打卡 ---------- */
  function takeDose(key, opt) {
    opt = opt || {};
    var dose = doseByKey(key);
    if (!dose) return null;
    if (logFor(key)) return null;
    var med = dose.med;
    var amount = num(opt.amount, num(med.doseAmount, 1));
    var takenAt = opt.takenAt ? new Date(opt.takenAt) : new Date();
    var lg = {
      id: uid(), medId: med.id, key: key,
      plannedAt: dose.at.toISOString(), takenAt: takenAt.toISOString(),
      status: 'taken', amount: amount, source: opt.source || 'app', note: opt.note || ''
    };
    state.logs.push(lg);
    med.stock = Math.max(0, round1(num(med.stock, 0) - amount));
    delete state.snoozes[key];
    emit();
    return lg;
  }

  function skipDose(key, note) {
    var dose = doseByKey(key);
    if (!dose) return null;
    if (logFor(key)) return null;
    var lg = {
      id: uid(), medId: dose.medId, key: key,
      plannedAt: dose.at.toISOString(), takenAt: null,
      status: 'skipped', amount: 0, source: 'app', note: note || ''
    };
    state.logs.push(lg);
    delete state.snoozes[key];
    emit();
    return lg;
  }

  function snooze(key, minutes) {
    state.snoozes[key] = Date.now() + Math.max(1, num(minutes, 10)) * 60000;
    emit();
  }

  function undoLog(id) {
    for (var i = 0; i < state.logs.length; i++) {
      if (state.logs[i].id === id) {
        var lg = state.logs[i];
        if (lg.status === 'taken') {
          var med = getMed(lg.medId);
          if (med) med.stock = round1(num(med.stock, 0) + num(lg.amount, 0));
        }
        state.logs.splice(i, 1);
        emit();
        return true;
      }
    }
    return false;
  }

  function updateLog(id, patch) {
    for (var i = 0; i < state.logs.length; i++) {
      if (state.logs[i].id === id) {
        Object.assign(state.logs[i], patch);
        emit();
        return true;
      }
    }
    return false;
  }

  function addManualLog(medId, when, amount, note) {
    var med = getMed(medId);
    if (!med) return null;
    var at = when instanceof Date ? when : new Date(when);
    var amt = num(amount, num(med.doseAmount, 1));
    var lg = {
      id: uid(), medId: medId, key: 'manual|' + uid(),
      plannedAt: at.toISOString(), takenAt: at.toISOString(),
      status: 'taken', amount: amt, source: 'manual', note: note || ''
    };
    state.logs.push(lg);
    med.stock = Math.max(0, round1(num(med.stock, 0) - amt));
    emit();
    return lg;
  }

  /* ---------- 药品维护 ---------- */
  function upsertMed(med) {
    if (med.id && getMed(med.id)) {
      var cur = getMed(med.id);
      Object.assign(cur, med);
      emit();
      return cur;
    }
    med.id = med.id || 'm' + uid();
    med.createdAt = Date.now();
    med.archived = false;
    state.meds.push(med);
    emit();
    return med;
  }

  function setArchived(id, v) {
    var m = getMed(id);
    if (!m) return;
    m.archived = !!v;
    emit();
  }

  function deleteMed(id) {
    state.meds = state.meds.filter(function (m) { return m.id !== id; });
    state.logs = state.logs.filter(function (l) { return l.medId !== id; });
    Object.keys(state.snoozes).forEach(function (k) {
      if (k.indexOf(id + '|') === 0) delete state.snoozes[k];
    });
    emit();
  }

  function purchase(medId, amount, note) {
    var med = getMed(medId);
    if (!med) return;
    var amt = Math.max(0, num(amount, 0));
    med.stock = round1(num(med.stock, 0) + amt);
    state.purchases.push({ id: uid(), medId: medId, amount: amt, at: Date.now(), note: note || '' });
    emit();
  }

  /* ---------- 统计与提醒项 ---------- */
  function dailyNeed(med) {
    var s = med.schedule || {};
    var times = (s.times || []).length;
    var amt = num(med.doseAmount, 1);
    if (s.type === 'prn') return 0;
    if (s.type === 'daily') return times * amt;
    if (s.type === 'weekly') return ((s.weekdays || []).length / 7) * times * amt;
    if (s.type === 'interval') return (times / Math.max(1, num(s.intervalDays, 2))) * amt;
    if (s.type === 'hourly') return (24 / Math.max(1, num(s.everyHours, 8))) * amt;
    return 0;
  }

  function medInfo(med) {
    var t = ymd(new Date());
    var need = dailyNeed(med);
    var left = need > 0 ? num(med.stock, 0) / need : Infinity;
    var expDays = med.expiry ? diffDays(t, med.expiry) : null;
    var out = num(med.stock, 0) < num(med.doseAmount, 1);
    var low = out || num(med.stock, 0) <= num(med.lowStock, 0) || (isFinite(left) && left <= 5);
    return {
      need: need,
      daysLeft: left,
      expDays: expDays,
      out: out,
      low: low,
      expiring: expDays !== null && expDays <= 30 && expDays >= 0,
      expired: expDays !== null && expDays < 0
    };
  }

  function dayStats(dateStr, now) {
    var doses = dosesFor(dateStr);
    if (!doses.length) return null;
    now = now || Date.now();
    var r = { total: doses.length, taken: 0, skipped: 0, missed: 0, pending: 0, upcoming: 0 };
    doses.forEach(function (d) {
      var s = statusOf(d, now);
      if (r[s] !== undefined) r[s] += 1;
    });
    return r;
  }

  function stats7(now) {
    now = now || Date.now();
    var t = ymd(new Date(now));
    var taken = 0, missed = 0, skipped = 0, denom = 0, days = 0;
    for (var i = 6; i >= 0; i--) {
      var st = dayStats(addDays(t, -i), now);
      if (!st) continue;
      taken += st.taken; missed += st.missed; skipped += st.skipped;
      denom += st.taken + st.missed + st.skipped;
      if (st.taken + st.missed + st.skipped > 0) days++;
    }
    var rate = denom ? Math.round((taken / denom) * 100) : 0;

    var streak = 0;
    for (var j = 0; j < 60; j++) {
      var ds = addDays(t, -j);
      var s = dayStats(ds, now);
      if (!s) { if (j === 0) continue; else break; }
      var done = s.taken + s.skipped + s.missed;
      if (done === 0) { if (j === 0) continue; else break; }
      if (s.missed > 0 || s.skipped > 0) break;
      if (j === 0 && s.pending + s.upcoming > 0) { continue; }
      streak++;
    }
    return { rate: rate, taken: taken, missed: missed, skipped: skipped, days: days, streak: streak };
  }

  function purchaseList() {
    return state.meds.filter(function (m) { return !m.archived; })
      .map(function (m) { return { med: m, info: medInfo(m) }; })
      .filter(function (x) { return x.info.low || x.info.expiring || x.info.expired; })
      .sort(function (a, b) {
        var rank = function (x) { return (x.info.out ? 0 : x.info.low ? 1 : x.info.expired ? 2 : 3); };
        return rank(a) - rank(b);
      });
  }

  function suggestQty(med) {
    var info = medInfo(med);
    if (!info.need) return 10;
    return Math.max(10, Math.ceil(info.need * 30));
  }

  /* ---------- 提醒强度元数据 ---------- */
  function nagMetaFor(key) { return state.nagMeta[key] || { count: 0, last: 0 }; }
  function markNagged(key) {
    var e = state.nagMeta[key] || { count: 0, last: 0 };
    e.count += 1;
    e.last = Date.now();
    state.nagMeta[key] = e;
    var keys = Object.keys(state.nagMeta);
    if (keys.length > 120) {
      keys.sort(function (a, b) { return (state.nagMeta[a].last || 0) - (state.nagMeta[b].last || 0); });
      keys.slice(0, 60).forEach(function (k) { delete state.nagMeta[k]; });
    }
    save();
    return e;
  }

  function setSettings(patch) {
    Object.assign(state.settings, patch);
    emit();
  }

  /* ---------- 导入导出 ---------- */
  function exportJson() { return JSON.stringify(state, null, 2); }
  function importJson(text) {
    var data = JSON.parse(text);
    if (!data || !Array.isArray(data.meds)) throw new Error('文件格式不正确');
    state = normalize(data);
    emit();
  }
  function resetDemo() { state = seedState(); emit(); }
  function clearAll() {
    state = blank();
    emit();
  }

  /* ---------- 启动 ---------- */
  state = load() || seedState();
  save();

  return {
    get state() { return state; },
    subscribe: function (f) { subs.push(f); },
    emit: emit,
    storageOk: function () { return storageOk; },

    // 工具
    ymd: ymd, parseYmd: parseYmd, addDays: addDays, atTime: atTime, hm: hm,
    diffDays: diffDays, todayStr: todayStr, weekName: function (d) { return WEEK[d]; },

    // 读取
    getMeds: getMeds, getMed: getMed,
    dosesFor: dosesFor, dosesForDate: dosesForDate,
    logFor: logFor, statusOf: statusOf, snoozeUntil: snoozeUntil,
    pendingDoses: pendingDoses, doseByKey: doseByKey, nextDose: nextDose,

    // 打卡
    takeDose: takeDose, skipDose: skipDose, snooze: snooze,
    undoLog: undoLog, updateLog: updateLog, addManualLog: addManualLog,

    // 药品
    upsertMed: upsertMed, setArchived: setArchived, deleteMed: deleteMed,
    purchase: purchase, medInfo: medInfo, dailyNeed: dailyNeed,

    // 统计
    dayStats: dayStats, stats7: stats7, purchaseList: purchaseList, suggestQty: suggestQty,

    // 提醒
    nagMetaFor: nagMetaFor, markNagged: markNagged,

    // 设置与数据
    setSettings: setSettings, exportJson: exportJson, importJson: importJson,
    resetDemo: resetDemo, clearAll: clearAll
  };
})();
