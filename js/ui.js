/* 用药助手 · 界面层 */
window.UI = (function () {
  'use strict';

  var W = ['日', '一', '二', '三', '四', '五', '六'];
  var COLORS = ['#4C9AFF', '#3DDC97', '#B98CFF', '#FFB020', '#FF6B8A', '#4DD0E1'];

  var view = 'today';
  var month = '';
  var daySel = '';
  var nagState = null;

  /* ---------- 小工具 ---------- */
  function $(s) { return document.querySelector(s); }
  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }
  function clamp(n, a, b) { return Math.max(a, Math.min(b, n)); }
  function pct(n) { return clamp(Math.round(n), 0, 100); }
  function dstr(d) {
    return d.getMonth() + 1 + '月' + d.getDate() + '日 周' + W[d.getDay()];
  }

  function greeting() {
    var h = new Date().getHours();
    if (h < 5) return '夜深了';
    if (h < 9) return '早上好';
    if (h < 12) return '上午好';
    if (h < 14) return '中午好';
    if (h < 18) return '下午好';
    if (h < 23) return '晚上好';
    return '夜深了';
  }

  function overdueText(dose) {
    var ms = Date.now() - dose.at.getTime();
    if (ms < 60000) return '刚刚';
    var m = Math.floor(ms / 60000);
    if (m < 60) return m + ' 分钟';
    var h = Math.floor(m / 60), mm = m % 60;
    if (h < 24) return h + ' 小时' + (mm ? ' ' + mm + ' 分' : '');
    return Math.floor(h / 24) + ' 天';
  }

  function timeOf(iso) {
    if (!iso) return '';
    var d = new Date(iso);
    return Store.hm(d);
  }

  function scheduleText(m) {
    var s = m.schedule || {};
    var t = (s.times || []).join(' / ');
    if (s.type === 'prn') return '按需服用';
    if (s.type === 'daily') return '每天 ' + t;
    if (s.type === 'weekly') return '每周' + (s.weekdays || []).map(function (d) { return W[d]; }).join('') + ' ' + t;
    if (s.type === 'interval') return '每 ' + (s.intervalDays || 2) + ' 天 ' + t;
    if (s.type === 'hourly') return '每 ' + (s.everyHours || 8) + ' 小时一次';
    return '未设置';
  }

  function daysText(info) {
    if (info.expired) return '已过期';
    if (!isFinite(info.daysLeft)) return '按需';
    if (info.daysLeft < 1) return '不足 1 天';
    return '约 ' + Math.floor(info.daysLeft) + ' 天';
  }

  /* ---------- 提示 ---------- */
  function toast(msg, warn) {
    var root = $('#toastRoot');
    if (!root) return;
    var el = document.createElement('div');
    el.className = 'toast' + (warn ? ' warn' : '');
    el.textContent = msg;
    root.appendChild(el);
    setTimeout(function () {
      el.classList.add('out');
      setTimeout(function () { el.remove(); }, 320);
    }, 2400);
  }

  /* ---------- 主题 ---------- */
  function applyTheme() {
    var s = Store.state.settings;
    document.documentElement.dataset.theme = s.theme === 'light' ? 'light' : 'dark';
    document.documentElement.classList.toggle('big-text', !!s.bigText);
  }

  /* ---------- 渲染外壳 ---------- */
  function render() {
    applyTheme();
    var sc = $('#screen');
    if (!sc) return;
    var top = sc.scrollTop;
    sc.innerHTML = ({
      today: vToday, meds: vMeds, logs: vLogs, shop: vShop, settings: vSettings
    }[view] || vToday)();
    renderNav();
    sc.scrollTop = top;
  }

  function renderNav() {
    var items = [
      { id: 'today', label: '今天' },
      { id: 'meds', label: '药品' },
      { id: 'logs', label: '记录' },
      { id: 'shop', label: '购药' },
      { id: 'settings', label: '我的' }
    ];
    var pending = Store.pendingDoses(Date.now()).length;
    $('#nav').innerHTML = items.map(function (it) {
      return '<button class="nav-item ' + (view === it.id ? 'on' : '') + '" data-act="nav" data-arg="' + it.id + '">' +
        '<span class="nav-ico">' + ICONS[it.id] + '</span><span class="nav-tx">' + it.label + '</span>' +
        (it.id === 'today' && pending ? '<i class="nav-badge">' + pending + '</i>' : '') +
        '</button>';
    }).join('');
  }

  var ICONS = {
    today: '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="8.2"/><path d="M8.6 12.2l2.4 2.4 4.4-4.8"/></svg>',
    meds: '<svg viewBox="0 0 24 24"><rect x="3.4" y="9.1" width="17.2" height="6.2" rx="3.1" transform="rotate(-45 12 12)"/><path d="M9.3 8.4l6.2 6.2"/></svg>',
    logs: '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="8.2"/><path d="M12 7.6v4.9l3.2 1.9"/></svg>',
    shop: '<svg viewBox="0 0 24 24"><path d="M4 5.6h2.3l2 10.1h9.3l1.9-7.3H7.1"/><circle cx="9.7" cy="19" r="1.2"/><circle cx="16.6" cy="19" r="1.2"/></svg>',
    settings: '<svg viewBox="0 0 24 24"><path d="M3.6 7.2h9.2M18.4 7.2h2M3.6 16.8h3.6M12.8 16.8h7.6"/><circle cx="15.6" cy="7.2" r="2.1"/><circle cx="10" cy="16.8" r="2.1"/></svg>'
  };

  /* ---------- 今天 ---------- */
  function ring(p) {
    var C = 2 * Math.PI * 42;
    var off = C * (1 - p / 100);
    return '<svg class="ring" viewBox="0 0 100 100">' +
      '<circle class="ring-bg" cx="50" cy="50" r="42"/>' +
      '<circle class="ring-fg" cx="50" cy="50" r="42" stroke-dasharray="' + C.toFixed(1) + '" stroke-dashoffset="' + off.toFixed(1) + '"/>' +
      '</svg>';
  }

  function vToday() {
    var now = Date.now();
    var t = Store.todayStr();
    var doses = Store.dosesFor(t);
    var stats = Store.dayStats(t, now) || { total: 0, taken: 0, skipped: 0, missed: 0, pending: 0, upcoming: 0 };
    var pending = Store.pendingDoses(now);
    var next = Store.nextDose(now);
    var s7 = Store.stats7(now);
    var p = stats.total ? Math.round(stats.taken / stats.total * 100) : 0;
    var d = new Date();

    var h = '<div class="view-head"><div>' +
      '<div class="eyebrow">' + dstr(d) + '</div>' +
      '<h1>' + greeting() + '</h1>' +
      '</div><button class="ghost-btn" data-act="quickLog">补记一次</button></div>';

    h += '<section class="hero">' +
      '<div class="hero-glow"></div>' +
      '<div class="ring-wrap">' + ring(p) +
      '<div class="ring-center"><b>' + p + '<i>%</i></b><span>今日</span></div></div>' +
      '<div class="hero-main">' +
      '<div class="hero-label">今天已服 <b>' + stats.taken + '</b> / ' + stats.total + ' 剂</div>' +
      (next
        ? '<div class="hero-next"><i class="dotc" style="background:' + next.med.color + '"></i><span>' +
          (Store.statusOf(next) === 'pending' ? '待服 ' : '下次 ') + next.time + ' · ' + esc(next.med.name) + '</span></div>'
        : '<div class="hero-next muted">' + (stats.total ? '今天的用药计划已全部处理' : '还没有添加药品') + '</div>') +
      '<div class="hero-sub">近 7 天依从率 ' + s7.rate + '% · 连续达标 ' + s7.streak + ' 天</div>' +
      '</div></section>';

    var last = lastTake();
    h += '<div class="last-take"><span class="lt-label">上次服药</span>' +
      (last ? '<b>' + last.time + '</b><span class="lt-name">' + esc(last.name) + '</span>'
            : '<b class="lt-none">今天还没有记录</b>') +
      '<button class="mini" data-act="quickLog">补记</button></div>';

    if (pending.length) {
      h += '<div class="section-head"><span class="section-title">待你确认</span><span class="count-pill">' + pending.length + '</span></div>';
      pending.forEach(function (dose) { h += pendingCard(dose); });
      h += '<button class="wide-ghost" data-act="nagNow">进入提醒模式（全屏重复提醒）</button>';
    }

    if (stats.missed) {
      h += '<div class="notice warn"><b>' + stats.missed + ' 次未记录</b><span>可能已漏服，可在下方时间轴补记</span></div>';
    }

    var shop = Store.purchaseList();
    if (shop.length) {
      var sx = shop[0], sm = sx.med;
      var sreason = sx.info.out ? '已经吃完了' : '只剩 ' + sm.stock + sm.doseUnit + '，约 ' + daysText(sx.info) + '的量';
      if (sx.info.expired) sreason = '已过期 ' + Math.abs(sx.info.expDays) + ' 天';
      else if (sx.info.expiring && !sx.info.low) sreason = sx.info.expDays + ' 天后过期';
      h += '<div class="notice row"><div class="notice-txt"><b>该买药了</b><span>' + esc(sm.name) + ' · ' + sreason + '</span></div>' +
        '<button class="mini" data-act="nav" data-arg="shop">去补货' + (shop.length > 1 ? ' ' + shop.length : '') + '</button></div>';
    }

    h += '<div class="section-head"><span class="section-title">今日用药计划</span><span class="section-sub">' + doses.length + ' 剂</span></div>';

    if (!doses.length) {
      h += emptyBox('今天没有用药安排', '去"药品"里添加药品和提醒时间');
    } else {
      h += '<div class="timeline">' + doses.map(function (x) { return tlItem(x, now); }).join('') + '</div>';
    }

    var prn = Store.getMeds().filter(function (m) { return (m.schedule || {}).type === 'prn'; });
    if (prn.length) {
      h += '<div class="section-head"><span class="section-title">按需用药</span><span class="section-sub">点了就记账扣库存</span></div>';
      h += '<div class="prn-row">' + prn.map(function (m) {
        return '<button class="prn-chip" data-act="prnLog" data-arg="' + m.id + '"><i style="background:' + m.color + '"></i>' + esc(m.name) + '</button>';
      }).join('') + '</div>';
    }

    h += '<div class="tip-card"><b>为什么关掉闹钟还会响？</b><p>未确认的剂次不会消失：每 ' +
      (Store.state.settings.nagMin || 5) + ' 分钟再提醒一次，超时越久越频繁（2~3 分钟）。点"已吃了"才会停。</p></div>';

    return h;
  }

  function pendingCard(dose) {
    var m = dose.med;
    var late = Date.now() - dose.at.getTime();
    var urgent = late > 30 * 60000;
    return '<article class="dose-card' + (urgent ? ' urgent' : '') + '">' +
      '<div class="dc-left"><span class="dc-time">' + dose.time + '</span>' +
      '<span class="dc-late">超时 ' + overdueText(dose) + '</span></div>' +
      '<div class="dc-body">' +
      '<div class="dc-name"><i class="dotc" style="background:' + m.color + '"></i>' + esc(m.name) + '</div>' +
      '<div class="dc-meta">' + m.doseAmount + m.doseUnit + ' · ' + esc(m.food) + (m.purpose ? ' · ' + esc(m.purpose) : '') + '</div>' +
      '<div class="dc-actions">' +
      '<button class="btn primary" data-act="take" data-arg="' + dose.key + '">已吃了</button>' +
      '<button class="btn ghost" data-act="snooze" data-arg="' + dose.key + '">推迟</button>' +
      '<button class="btn ghost danger" data-act="skip" data-arg="' + dose.key + '">跳过</button>' +
      '</div></div></article>';
  }

  function tlItem(dose, now) {
    var st = Store.statusOf(dose, now);
    var lg = Store.logFor(dose.key);
    var snoozed = Store.snoozeUntil(dose.key);
    var m = dose.med;
    var chipTx = { taken: '已服', skipped: '已跳过', pending: '待确认', upcoming: '待提醒', missed: '已漏服' }[st];
    if (st === 'taken' && lg) chipTx = '已服 ' + timeOf(lg.takenAt);
    if (st === 'pending' && snoozed > now) chipTx = '推迟至 ' + Store.hm(new Date(snoozed));
    if (st === 'missed') chipTx = '未记录';

    var h = '<div class="tl-item ' + st + '">' +
      '<div class="tl-time">' + dose.time + '</div>' +
      '<div class="tl-line"><i class="tl-dot" style="background:' + m.color + '"></i></div>' +
      '<div class="tl-body">' +
      '<div class="tl-top"><span class="tl-name">' + esc(m.name) + '</span>' +
      '<span class="chip ' + st + '">' + chipTx + '</span></div>' +
      '<div class="tl-meta">' + m.doseAmount + m.doseUnit + ' · ' + esc(m.food) + '</div>';

    if (st === 'pending') {
      h += '<div class="tl-acts">' +
        '<button class="mini primary" data-act="take" data-arg="' + dose.key + '">已吃</button>' +
        '<button class="mini" data-act="snooze" data-arg="' + dose.key + '">推迟</button>' +
        '<button class="mini" data-act="skip" data-arg="' + dose.key + '">跳过</button>' +
        '</div>';
    } else if (st === 'missed' || st === 'skipped') {
      h += '<div class="tl-acts"><button class="mini" data-act="quickLog" data-arg="' + dose.medId + '">补记</button>' +
        (lg ? '<button class="mini danger" data-act="undoLog" data-arg="' + lg.id + '">撤销记录</button>' : '') + '</div>';
    } else if (st === 'taken' && lg) {
      h += '<div class="tl-acts"><button class="mini" data-act="undoLog" data-arg="' + lg.id + '">撤销</button></div>';
    }
    return h + '</div></div>';
  }

  function lastTake() {
    var t = Store.todayStr();
    var best = null;
    Store.state.logs.forEach(function (l) {
      if (l.status !== 'taken' || !l.takenAt) return;
      if (Store.ymd(new Date(l.takenAt)) !== t) return;
      if (!best || new Date(l.takenAt).getTime() > new Date(best.takenAt).getTime()) best = l;
    });
    if (!best) return null;
    var m = Store.getMed(best.medId);
    return { time: timeOf(best.takenAt), name: m ? m.name : '已删除药品' };
  }

  function emptyBox(title, sub) {
    return '<div class="empty"><div class="empty-ico">' + ICONS.meds + '</div><b>' + title + '</b><span>' + sub + '</span></div>';
  }

  /* ---------- 药品 ---------- */
  function vMeds() {
    var meds = Store.getMeds();
    var infos = meds.map(function (m) { return { m: m, info: Store.medInfo(m) }; });
    var lowN = infos.filter(function (x) { return x.info.low || x.info.out; }).length;
    var expN = infos.filter(function (x) { return x.info.expiring || x.info.expired; }).length;

    var h = '<div class="view-head"><div><div class="eyebrow">共 ' + meds.length + ' 种在服</div><h1>我的药箱</h1></div>' +
      '<button class="primary-btn" data-act="addMed">＋ 添加</button></div>';

    h += '<div class="mini-row">' +
      '<button class="mini-card ' + (lowN ? 'warn' : '') + '" data-act="nav" data-arg="shop"><b>' + lowN + '</b><span>需补货</span></button>' +
      '<button class="mini-card ' + (expN ? 'danger' : '') + '" data-act="nav" data-arg="shop"><b>' + expN + '</b><span>近效期</span></button>' +
      '<div class="mini-card"><b>' + meds.length + '</b><span>在服药品</span></div>' +
      '</div>';

    if (!meds.length) return h + emptyBox('药箱是空的', '先添加一种药，再设置提醒时间');

    h += '<div class="med-list">' + infos.map(function (x) { return medCard(x.m, x.info); }).join('') + '</div>';

    var archived = Store.getMeds(true).filter(function (m) { return m.archived; });
    if (archived.length) {
      h += '<div class="section-head"><span class="section-title">已停用</span></div>';
      h += '<div class="arch-list">' + archived.map(function (m) {
        return '<div class="arch-row"><span>' + esc(m.name) + '</span><button class="mini" data-act="unarchive" data-arg="' + m.id + '">恢复</button></div>';
      }).join('') + '</div>';
    }
    return h;
  }

  function medCard(m, info) {
    var p = 100;
    if (isFinite(info.daysLeft)) p = pct(info.daysLeft / 14 * 100);
    var tags = '';
    if (info.out) tags += '<span class="tag danger">已吃完</span>';
    else if (info.low) tags += '<span class="tag warn">需补货</span>';
    if (info.expired) tags += '<span class="tag danger">已过期</span>';
    else if (info.expiring) tags += '<span class="tag warn">' + info.expDays + ' 天到期</span>';

    return '<article class="med-card" data-act="medSheet" data-arg="' + m.id + '">' +
      '<div class="med-top"><i class="med-dot" style="background:' + m.color + '"></i>' +
      '<div class="med-name">' + esc(m.name) + (m.strength ? '<em>' + esc(m.strength) + '</em>' : '') + '</div></div>' +
      (tags ? '<div class="med-tags">' + tags + '</div>' : '') +
      '<div class="med-sch">' + scheduleText(m) + ' · 每次 ' + m.doseAmount + m.doseUnit + ' · ' + esc(m.food) + '</div>' +
      '<div class="stock-row"><div class="stock-bar"><i style="width:' + p + '%;background:' + m.color + '"></i></div>' +
      '<span>剩 ' + m.stock + m.doseUnit + ' · ' + daysText(info) + '</span></div>' +
      '</article>';
  }

  /* ---------- 记录 ---------- */
  function vLogs() {
    var now = Date.now();
    var t = Store.todayStr();
    var s7 = Store.stats7(now);
    if (!daySel) daySel = t;

    var h = '<div class="view-head"><div><div class="eyebrow">用药档案</div><h1>吃药记录</h1></div>' +
      '<button class="ghost-btn" data-act="quickLog">补记</button></div>';

    h += '<div class="stat-row">' +
      '<div class="stat"><b>' + s7.rate + '<i>%</i></b><span>近 7 天依从率</span></div>' +
      '<div class="stat"><b>' + s7.missed + '</b><span>漏服次数</span></div>' +
      '<div class="stat"><b>' + s7.streak + '</b><span>连续达标天数</span></div>' +
      '</div>';

    h += calendar();

    var st = Store.dayStats(daySel, now);
    var dl = new Date(daySel + 'T00:00:00');
    h += '<div class="day-head"><b>' + (dl.getMonth() + 1) + '月' + dl.getDate() + '日 周' + W[dl.getDay()] + '</b>' +
      '<span>' + (st ? st.taken + '/' + st.total + ' 已服' : '无用药计划') + '</span></div>';

    if (!st) {
      h += emptyBox('这天没有用药安排', '');
      return h;
    }

    var doses = Store.dosesFor(daySel);
    h += '<div class="log-list">' + doses.map(function (d) {
      var s = Store.statusOf(d, now);
      var lg = Store.logFor(d.key);
      var label = { taken: '已服', skipped: '跳过', pending: '待确认', upcoming: '未到时间', missed: '未记录' }[s];
      var extra = lg && lg.status === 'taken' ? ' · ' + timeOf(lg.takenAt) + ' 打卡' : (lg && lg.note ? ' · ' + esc(lg.note) : '');
      return '<div class="log-row ' + s + '">' +
        '<div class="log-time">' + d.time + '</div>' +
        '<div class="log-main"><div class="log-name">' + esc(d.med.name) + '</div>' +
        '<div class="log-sub">' + d.med.doseAmount + d.med.doseUnit + ' · ' + esc(d.med.food) + extra + '</div></div>' +
        '<div class="log-right"><span class="chip ' + s + '">' + label + '</span>' +
        (lg ? '<button class="mini danger" data-act="undoLog" data-arg="' + lg.id + '">撤销</button>' : '') +
        (s === 'missed' ? '<button class="mini" data-act="quickLog" data-arg="' + d.medId + '">补记</button>' : '') +
        '</div></div>';
    }).join('') + '</div>';

    var manual = Store.state.logs.filter(function (l) {
      return l.source === 'manual' && Store.ymd(new Date(l.takenAt || l.plannedAt)) === daySel;
    });
    if (manual.length) {
      h += '<div class="section-head"><span class="section-title">补记 / 按需</span></div><div class="log-list">' +
        manual.map(function (l) {
          var m = Store.getMed(l.medId);
          return '<div class="log-row taken"><div class="log-time">' + timeOf(l.takenAt) + '</div>' +
            '<div class="log-main"><div class="log-name">' + esc(m ? m.name : '已删除药品') + '</div>' +
            '<div class="log-sub">' + l.amount + (m ? m.doseUnit : '') + ' · 手动记录' + (l.note ? ' · ' + esc(l.note) : '') + '</div></div>' +
            '<div class="log-right"><span class="chip taken">已服</span>' +
            '<button class="mini danger" data-act="undoLog" data-arg="' + l.id + '">撤销</button></div></div>';
        }).join('') + '</div>';
    }
    return h;
  }

  function calendar() {
    var base = Store.parseYmd(month + '-01');
    var y = base.getFullYear(), mo = base.getMonth();
    var first = new Date(y, mo, 1);
    var pad = (first.getDay() + 6) % 7;
    var dim = new Date(y, mo + 1, 0).getDate();
    var today = Store.todayStr();
    var now = Date.now();

    var cells = '';
    for (var i = 0; i < pad; i++) cells += '<span class="cal-cell blank"></span>';
    for (var d = 1; d <= dim; d++) {
      var ds = y + '-' + String(mo + 1).padStart(2, '0') + '-' + String(d).padStart(2, '0');
      var st = Store.dayStats(ds, now);
      var cls = '';
      if (st) {
        var done = st.taken + st.missed + st.skipped;
        if (st.missed > 0 || st.skipped > 0) cls = 'bad';
        else if (st.taken === st.total) cls = 'good';
        else if (done > 0 || st.pending > 0) cls = 'part';
      }
      cells += '<button class="cal-cell ' + cls + (ds === daySel ? ' sel' : '') + (ds === today ? ' today' : '') + '" data-act="pickDay" data-arg="' + ds + '">' +
        '<span>' + d + '</span><i class="cal-dot"></i></button>';
    }

    return '<div class="cal"><div class="cal-head"><button class="cal-nav" data-act="shiftMonth" data-n="-1">‹</button>' +
      '<b>' + y + ' 年 ' + (mo + 1) + ' 月</b>' +
      '<button class="cal-nav" data-act="shiftMonth" data-n="1">›</button></div>' +
      '<div class="cal-week">' + ['一', '二', '三', '四', '五', '六', '日'].map(function (x) { return '<span>' + x + '</span>'; }).join('') + '</div>' +
      '<div class="cal-grid">' + cells + '</div>' +
      '<div class="cal-legend"><i class="good"></i>全部完成<i class="part"></i>部分<i class="bad"></i>有漏服</div></div>';
  }

  /* ---------- 购药 ---------- */
  function vShop() {
    var list = Store.purchaseList();
    var h = '<div class="view-head"><div><div class="eyebrow">库存与效期预警</div><h1>购药提醒</h1></div></div>';

    if (!list.length) {
      return h + '<div class="empty big"><div class="empty-ico">' + ICONS.shop + '</div>' +
        '<b>暂时不用买药</b><span>库存充足、效期正常。用完或快过期时会出现在这里。</span></div>';
    }

    h += '<div class="shop-note">按当前用法估算可服用天数，剩余 ≤5 天或效期 ≤30 天即提醒。</div>';

    h += list.map(function (x) {
      var m = x.med, info = x.info;
      var reason = '';
      if (info.out) reason = '已经吃完了';
      else if (info.low) reason = '只剩 ' + m.stock + m.doseUnit + '，约 ' + daysText(info) + '的量';
      if (info.expired) reason += (reason ? '；' : '') + '已过期 ' + Math.abs(info.expDays) + ' 天';
      else if (info.expiring) reason += (reason ? '；' : '') + info.expDays + ' 天后过期';
      var qty = Store.suggestQty(m);
      return '<article class="shop-item">' +
        '<div class="shop-top"><i class="med-dot" style="background:' + m.color + '"></i>' +
        '<div class="shop-name">' + esc(m.name) + '<em>' + esc(m.strength) + '</em></div>' +
        '<span class="tag ' + (info.out || info.expired ? 'danger' : 'warn') + '">' + (info.out ? '已吃完' : info.expired ? '已过期' : info.expiring ? '近效期' : '库存不足') + '</span></div>' +
        '<div class="shop-reason">' + reason + '</div>' +
        '<div class="shop-foot"><span>建议补 ' + qty + m.doseUnit + '</span>' +
        '<button class="btn primary sm" data-act="purchase" data-arg="' + m.id + '">已购买</button></div>' +
        '</article>';
    }).join('');

    h += '<button class="wide-ghost" data-act="copyList">复制购物清单</button>';
    h += '<div class="tip-card"><b>关于"买药"提醒</b><p>库存按每次打卡自动扣减，所以这里的"还能吃几天"是真实估算；补货后库存自动累加。</p></div>';
    return h;
  }

  /* ---------- 设置 ---------- */
  function vSettings() {
    var s = Store.state.settings;
    var pending = Store.pendingDoses(Date.now()).length;

    function row(label, sub, ctrl) {
      return '<div class="set-row"><div class="set-txt"><b>' + label + '</b>' + (sub ? '<span>' + sub + '</span>' : '') + '</div>' + ctrl + '</div>';
    }
    function sw(key, on) {
      return '<button class="switch ' + (on ? 'on' : '') + '" data-act="toggle" data-arg="' + key + '" aria-checked="' + on + '"></button>';
    }
    function seg(key, val, opts) {
      return '<div class="seg">' + opts.map(function (o) {
        return '<button class="' + (String(val) === String(o.v) ? 'on' : '') + '" data-act="setNum" data-arg="' + key + '" data-n="' + o.v + '"' +
          (/^[a-z]/.test(String(o.v)) ? ' data-type="str"' : '') + '>' + o.t + '</button>';
      }).join('') + '</div>';
    }

    var h = '<div class="view-head"><div><div class="eyebrow">提醒与数据</div><h1>我的</h1></div></div>';

    h += '<div class="group"><div class="group-title">提醒强度</div>' +
      row('重复提醒间隔', '未确认就一直按这个节奏提醒', seg('nagMin', s.nagMin, [{ v: 3, t: '3 分' }, { v: 5, t: '5 分' }, { v: 10, t: '10 分' }, { v: 15, t: '15 分' }])) +
      row('超时加密', '超时 15 分钟后缩短到 3 分钟，1 小时后再缩到 2 分钟', sw('escalate', s.escalate)) +
      row('声音', '需要先点过页面一次以启用音频', sw('sound', s.sound)) +
      row('震动', '移动端有效', sw('vibrate', s.vibrate)) +
      row('系统通知', '授权后可在后台弹出通知', sw('notify', s.notify)) +
      row('夜间免打扰', '开启后仅静音，提醒仍会保留', sw('quiet', s.quiet)) +
      (s.quiet ? '<div class="set-row"><div class="set-txt"><b>免打扰时段</b></div><div class="row-inputs">' +
        '<input type="time" data-set="quietStart" value="' + s.quietStart + '"><span>—</span>' +
        '<input type="time" data-set="quietEnd" value="' + s.quietEnd + '"></div></div>' : '') +
      row('补服窗口', '超过这个时间就不再算"待确认"，转为漏服', seg('catchupHours', s.catchupHours, [{ v: 6, t: '6 小时' }, { v: 12, t: '12 小时' }, { v: 24, t: '24 小时' }])) +
      '</div>';

    h += '<div class="group"><div class="group-title">外观</div>' +
      row('主题', '', seg('theme', s.theme, [{ v: 'dark', t: '深色' }, { v: 'light', t: '浅色' }])) +
      row('大字号', '给家里长辈用', sw('bigText', s.bigText)) +
      '</div>';

    h += '<div class="group"><div class="group-title">测试</div>' +
      row('立即触发一次提醒', pending ? '当前有 ' + pending + ' 个待服用剂次' : '将模拟一条到点提醒', '<button class="btn primary sm" data-act="testNag">试一下</button>') +
      '</div>';

    h += '<div class="group"><div class="group-title">数据</div>' +
      row('导出备份', '生成 JSON 文件保存到本地', '<button class="btn ghost sm" data-act="exportData">导出</button>') +
      row('导入备份', '会用文件覆盖当前数据', '<button class="btn ghost sm" data-act="importData">导入</button>') +
      row('恢复演示数据', '重置为示例药品与记录', '<button class="btn ghost sm" data-act="resetDemo">重置</button>') +
      row('清空全部', '删除所有药品与记录', '<button class="btn ghost sm danger" data-act="clearAll">清空</button>') +
      '</div>';

    h += '<div class="about"><b>用药助手</b><p>核心只有一件事：在你说"吃过了"之前，提醒不会停。<br>' +
      '数据保存在本机浏览器，导出备份可换设备使用。</p>' +
      (Store.storageOk() ? '' : '<p class="warn">当前环境无法写入本地存储，刷新后会丢失数据。</p>') + '</div>';

    return h;
  }

  /* ---------- 弹层 ---------- */
  function openSheet(html, cls) {
    var root = $('#sheetRoot');
    root.style.zIndex = nagState ? '140' : '';
    root.innerHTML = '<div class="veil" data-act="closeSheet"></div><div class="sheet ' + (cls || '') + '">' + html + '</div>';
    root.classList.add('open');
    document.body.classList.add('locked');
    requestAnimationFrame(function () { var s = root.querySelector('.sheet'); if (s) s.classList.add('in'); });
  }

  function closeSheet() {
    var root = $('#sheetRoot');
    if (!root) return;
    root.classList.remove('open');
    root.innerHTML = '';
    if (!nagState) document.body.classList.remove('locked');
  }

  function sheetHead(title, sub) {
    return '<div class="sheet-head"><div><b>' + title + '</b>' + (sub ? '<span>' + sub + '</span>' : '') + '</div>' +
      '<button class="x-btn" data-act="closeSheet">✕</button></div>';
  }

  function timeRow(t) {
    return '<div class="time-row"><input type="time" class="time-input" value="' + t + '"><button type="button" class="mini-x" data-act="delTime">×</button></div>';
  }

  function field(label, inner, hint) {
    return '<label class="field"><span>' + label + '</span>' + inner + (hint ? '<em>' + hint + '</em>' : '') + '</label>';
  }

  function medSheet(med) {
    var isNew = !med;
    var m = med || {
      name: '', form: '片剂', strength: '', purpose: '', doseAmount: 1, doseUnit: '片',
      stock: 30, lowStock: 6, expiry: Store.addDays(Store.todayStr(), 365), food: '饭后',
      color: COLORS[0], notes: '', schedule: { type: 'daily', times: ['08:00'], weekdays: [0, 1, 2, 3, 4, 5, 6], intervalDays: 2, everyHours: 8, startTime: '08:00' },
      startDate: Store.todayStr(), endDate: ''
    };
    var s = m.schedule || {};
    var type = s.type || 'daily';
    var times = (s.times && s.times.length ? s.times : ['08:00']);

    var h = '<form id="medForm" data-id="' + (m.id || '') + '">' +
      sheetHead(isNew ? '添加药品' : '编辑药品', isNew ? '填好用法，提醒就会自动排班' : esc(m.name)) +
      '<div class="sheet-body">';

    h += '<div class="fgroup-title">基本信息</div>' +
      field('药品名称', '<input name="name" value="' + esc(m.name) + '" placeholder="例如：二甲双胍缓释片" required>') +
      '<div class="grid2">' +
      field('规格', '<input name="strength" value="' + esc(m.strength) + '" placeholder="0.5g / 20mg">') +
      field('剂型', '<select name="form">' + ['片剂', '胶囊', '颗粒', '口服液', '滴剂', '喷雾', '注射', '外用'].map(function (x) {
        return '<option ' + (x === m.form ? 'selected' : '') + '>' + x + '</option>';
      }).join('') + '</select>') +
      '</div>' +
      field('用途', '<input name="purpose" value="' + esc(m.purpose) + '" placeholder="例如：控制血糖">');

    h += '<div class="fgroup-title">用法用量</div>' +
      '<div class="grid2">' +
      field('每次用量', '<input name="doseAmount" type="number" step="0.5" min="0.5" value="' + m.doseAmount + '">') +
      field('单位', '<input name="doseUnit" value="' + esc(m.doseUnit) + '" placeholder="片 / 粒 / ml">') +
      '</div>' +
      field('服用时间', '<select name="food">' + ['饭前', '饭后', '随餐', '空腹', '睡前', '不限'].map(function (x) {
        return '<option ' + (x === m.food ? 'selected' : '') + '>' + x + '</option>';
      }).join('') + '</select>');

    h += '<div class="fgroup-title">提醒方案</div>' +
      field('频率', '<select name="type" id="schedType">' +
        [['daily', '每天'], ['weekly', '每周指定几天'], ['interval', '隔几天一次'], ['hourly', '每 N 小时'], ['prn', '按需（不提醒）']]
          .map(function (x) { return '<option value="' + x[0] + '" ' + (x[0] === type ? 'selected' : '') + '>' + x[1] + '</option>'; }).join('') +
        '</select>');

    h += '<div class="fgroup" data-grp="times"><span class="flabel">提醒时间点</span><div id="timeList">' +
      times.map(timeRow).join('') + '</div>' +
      '<button type="button" class="mini-btn" data-act="addTime">＋ 添加时间</button></div>';

    h += '<div class="fgroup" data-grp="week"><span class="flabel">星期</span><div class="wd-row">' +
      [1, 2, 3, 4, 5, 6, 0].map(function (i) {
        var on = (s.weekdays || []).indexOf(i) >= 0;
        return '<button type="button" class="wd ' + (on ? 'on' : '') + '" data-act="toggleWd" data-n="' + i + '">' + W[i] + '</button>';
      }).join('') + '</div></div>';

    h += '<div class="fgroup" data-grp="interval">' +
      field('每隔几天', '<input name="intervalDays" type="number" min="2" max="30" value="' + (s.intervalDays || 2) + '">') +
      '</div>';

    h += '<div class="fgroup" data-grp="hourly"><div class="grid2">' +
      field('每几小时', '<input name="everyHours" type="number" min="1" max="24" value="' + (s.everyHours || 8) + '">') +
      field('首次时间', '<input name="startTime" type="time" value="' + (s.startTime || '08:00') + '">') +
      '</div></div>';

    h += '<div class="fgroup"><div class="grid2">' +
      field('开始日期', '<input name="startDate" type="date" value="' + (m.startDate || '') + '">') +
      field('结束日期', '<input name="endDate" type="date" value="' + (m.endDate || '') + '">', '留空表示长期服用') +
      '</div></div>';

    h += '<div class="fgroup-title">库存与效期</div><div class="grid2">' +
      field('当前库存', '<input name="stock" type="number" step="0.5" min="0" value="' + m.stock + '">') +
      field('低库存提醒', '<input name="lowStock" type="number" step="1" min="0" value="' + m.lowStock + '">') +
      '</div>' +
      field('有效期至', '<input name="expiry" type="date" value="' + (m.expiry || '') + '">', '临期 30 天会进购药清单') +
      '<div class="fgroup"><span class="flabel">标记颜色</span><div class="sw-row">' +
      COLORS.map(function (c) { return '<button type="button" class="sw ' + (c === m.color ? 'on' : '') + '" data-act="pickColor" data-arg="' + c + '" style="background:' + c + '"></button>'; }).join('') +
      '</div></div>' +
      field('备注', '<textarea name="notes" rows="2" placeholder="服药注意事项">' + esc(m.notes) + '</textarea>');

    h += '</div><div class="sheet-foot">' +
      '<button type="button" class="btn ghost" data-act="closeSheet">取消</button>' +
      '<button type="submit" class="btn primary">保存</button></div></form>';

    openSheet(h);
    syncSchedType(type);
  }

  function syncSchedType(type) {
    var root = $('#sheetRoot');
    if (!root) return;
    var show = function (name, on) {
      var el = root.querySelector('[data-grp="' + name + '"]');
      if (el) el.style.display = on ? '' : 'none';
    };
    show('times', type !== 'prn' && type !== 'hourly');
    show('week', type === 'weekly');
    show('interval', type === 'interval');
    show('hourly', type === 'hourly');
  }

  function medDetailSheet(m) {
    var info = Store.medInfo(m);
    var next = Store.dosesFor(Store.todayStr()).filter(function (d) { return d.medId === m.id; })[0];
    var h = sheetHead(esc(m.name), esc(m.strength) + ' · ' + m.form) +
      '<div class="sheet-body">' +
      '<div class="detail-grid">' +
      '<div><span>用法</span><b>' + m.doseAmount + m.doseUnit + ' · ' + esc(m.food) + '</b></div>' +
      '<div><span>频率</span><b>' + scheduleText(m) + '</b></div>' +
      '<div><span>剩余</span><b>' + m.stock + m.doseUnit + '（' + daysText(info) + '）</b></div>' +
      '<div><span>有效期</span><b>' + (m.expiry || '未填') + (info.expDays !== null ? '（' + (info.expDays >= 0 ? info.expDays + ' 天' : '已过期') + '）' : '') + '</b></div>' +
      '<div><span>用途</span><b>' + (esc(m.purpose) || '—') + '</b></div>' +
      '<div><span>今天</span><b>' + (next ? next.time : '无安排') + '</b></div>' +
      '</div>' +
      (m.notes ? '<div class="note-box">' + esc(m.notes) + '</div>' : '') +
      '</div><div class="sheet-foot col">' +
      '<button class="btn primary" data-act="editMed" data-arg="' + m.id + '">编辑</button>' +
      '<div class="row2">' +
      '<button class="btn ghost" data-act="purchase" data-arg="' + m.id + '">补货</button>' +
      '<button class="btn ghost" data-act="quickLog" data-arg="' + m.id + '">记一次</button>' +
      '</div>' +
      '<div class="row2">' +
      '<button class="btn ghost" data-act="archive" data-arg="' + m.id + '">停用</button>' +
      '<button class="btn ghost danger" data-act="deleteMed" data-arg="' + m.id + '">删除</button>' +
      '</div></div>';
    openSheet(h);
  }

  function quickLogSheet(medId) {
    var meds = Store.getMeds();
    if (!meds.length) { toast('先添加一种药品'); return; }
    var now = new Date();
    var local = Store.ymd(now) + 'T' + Store.hm(now);
    var cur = medId || meds[0].id;
    var h = '<form id="quickForm">' + sheetHead('补记一次服药', '吃完忘了打卡时用') +
      '<div class="sheet-body">' +
      field('药品', '<select name="medId">' + meds.map(function (m) {
        return '<option value="' + m.id + '" ' + (m.id === cur ? 'selected' : '') + '>' + esc(m.name) + '</option>';
      }).join('') + '</select>') +
      field('服用时间', '<input name="when" type="datetime-local" value="' + local + '">') +
      field('用量', '<input name="amount" type="number" step="0.5" min="0.5" value="' + (Store.getMed(cur) ? Store.getMed(cur).doseAmount : 1) + '">') +
      field('备注', '<input name="note" placeholder="可选，例如：早上的药忘了点">') +
      '</div><div class="sheet-foot"><button type="button" class="btn ghost" data-act="closeSheet">取消</button>' +
      '<button type="submit" class="btn primary">保存记录</button></div></form>';
    openSheet(h);
  }

  function purchaseSheet(medId) {
    var m = Store.getMed(medId);
    if (!m) return;
    var h = '<form id="buyForm" data-id="' + medId + '">' + sheetHead('补货入库', esc(m.name)) +
      '<div class="sheet-body">' +
      '<div class="buy-hint">当前库存 <b>' + m.stock + m.doseUnit + '</b>，按用量约 ' + daysText(Store.medInfo(m)) + '</div>' +
      field('补货数量（' + m.doseUnit + '）', '<input name="amount" type="number" step="1" min="1" value="' + Store.suggestQty(m) + '">', '1 盒 30 片就填 30') +
      field('备注', '<input name="note" placeholder="可选，例如：社区医院">') +
      '</div><div class="sheet-foot"><button type="button" class="btn ghost" data-act="closeSheet">取消</button>' +
      '<button type="submit" class="btn primary">确认入库</button></div></form>';
    openSheet(h);
  }

  function snoozeSheet(key) {
    var h = sheetHead('推迟多久？', '推迟期间不再打扰，到点重新提醒') +
      '<div class="sheet-body"><div class="opt-grid">' +
      [5, 10, 30, 60].map(function (n) {
        return '<button class="opt" data-act="doSnooze" data-arg="' + key + '" data-n="' + n + '">' + n + ' 分钟</button>';
      }).join('') + '</div>' +
      '<p class="small-note">推迟只是延后，不会记为已服药。</p></div>';
    openSheet(h, 'narrow');
  }

  function skipSheet(key) {
    var dose = Store.doseByKey(key);
    var h = '<form id="skipForm" data-key="' + key + '">' + sheetHead('这一次不吃？', dose ? dose.med.name + ' · ' + dose.time : '') +
      '<div class="sheet-body"><p class="small-note">跳过会记入档案，之后可以在记录里补记或撤销。</p>' +
      '<div class="reason-row">' +
      ['忘记带药', '身体不适', '医生让停', '其他'].map(function (r, i) {
        return '<button type="button" class="reason ' + (i === 0 ? 'on' : '') + '" data-act="pickReason">' + r + '</button>';
      }).join('') + '</div>' +
      '</div><div class="sheet-foot"><button type="button" class="btn ghost" data-act="closeSheet">再想想</button>' +
      '<button type="submit" class="btn danger">确认跳过</button></div></form>';
    openSheet(h, 'narrow');
  }

  /* ---------- 提醒全屏 ---------- */
  function openNag(dose, meta) {
    nagState = { dose: dose, meta: meta };
    var m = dose.med;
    var s = Store.state.settings;
    var late = Date.now() - dose.at.getTime();
    var h = '<div class="nag' + (late > 30 * 60000 ? ' late' : '') + '">' +
      '<div class="nag-glow"></div>' +
      '<div class="nag-top"><span class="nag-count">第 ' + meta.count + ' 次提醒</span><span class="nag-plan">计划 ' + dose.time + '</span></div>' +
      '<div class="nag-visual"><span class="pulse"></span><span class="pulse p2"></span>' +
      '<div class="pill-ico" style="--c:' + m.color + '">' +
      '<svg viewBox="0 0 64 64"><rect x="6" y="22" width="52" height="20" rx="10" transform="rotate(-40 32 32)"/><path d="M17.5 15.5l31 31"/></svg>' +
      '</div></div>' +
      '<div class="nag-body">' +
      '<div class="nag-time" id="nagOver">已超时 ' + overdueText(dose) + '</div>' +
      '<h2 class="nag-name">' + esc(m.name) + '</h2>' +
      '<div class="nag-dose">' + m.doseAmount + m.doseUnit + ' · ' + esc(m.food) + (m.strength ? ' · ' + esc(m.strength) : '') + '</div>' +
      (m.notes ? '<div class="nag-note">' + esc(m.notes) + '</div>' : '') +
      '</div>' +
      '<div class="nag-actions">' +
      '<button class="nag-take" data-act="nagTake">我已经吃了</button>' +
      '<div class="nag-sub">' +
      '<button data-act="nagSnooze">推迟 10 分钟</button>' +
      '<button data-act="nagSkip">今天不吃</button>' +
      '</div>' +
      '</div>' +
      '<p class="nag-foot">每 ' + (s.nagMin || 5) + ' 分钟重复提醒，直到你确认 · 关闭页面无效</p>' +
      '</div>';
    var root = $('#nagRoot');
    root.innerHTML = h;
    root.classList.add('open');
    document.body.classList.add('locked');
  }

  function tickNag() {
    if (!nagState) return;
    var el = $('#nagOver');
    if (el) {
      var late = Date.now() - nagState.dose.at.getTime();
      el.textContent = '已超时 ' + overdueText(nagState.dose);
      var wrap = $('.nag');
      if (wrap) wrap.classList.toggle('late', late > 30 * 60000);
    }
  }

  function closeNag() {
    nagState = null;
    var root = $('#nagRoot');
    if (root) { root.classList.remove('open'); root.innerHTML = ''; }
    if (!$('#sheetRoot').classList.contains('open')) document.body.classList.remove('locked');
    Reminder.closed();
  }

  function isNagOpen() { return !!nagState; }

  /* ---------- 事件 ---------- */
  function onClick(e) {
    var el = e.target.closest('[data-act]');
    if (!el) {
      if (e.target.closest('.nag') && !e.target.closest('button')) toast('请先确认这条提醒');
      return;
    }
    var act = el.dataset.act;
    var arg = el.dataset.arg;
    var n = el.dataset.n;

    switch (act) {
      case 'nav':
        view = arg;
        closeSheet();
        render();
        $('#screen').scrollTop = 0;
        break;
      case 'addMed': medSheet(null); break;
      case 'editMed': {
        var mm = Store.getMed(arg);
        closeSheet();
        setTimeout(function () { medSheet(mm); }, 60);
        break;
      }
      case 'medSheet': medDetailSheet(Store.getMed(arg)); break;
      case 'closeSheet': closeSheet(); break;

      case 'take': {
        var dose = Store.doseByKey(arg);
        if (!dose) break;
        Store.takeDose(arg, { source: 'app' });
        var left = Store.getMed(dose.medId).stock;
        toast('已记录 ' + dose.time + ' · 剩余 ' + left + dose.med.doseUnit);
        if (isNagOpen()) { closeNag(); setTimeout(afterNag, 500); }
        break;
      }
      case 'snooze': snoozeSheet(arg); break;
      case 'doSnooze': {
        Store.snooze(arg, Number(n));
        closeSheet();
        if (isNagOpen()) { closeNag(); setTimeout(afterNag, 400); }
        toast('已推迟 ' + n + ' 分钟');
        break;
      }
      case 'skip': skipSheet(arg); break;
      case 'pickReason': {
        Array.prototype.forEach.call(document.querySelectorAll('.reason'), function (x) { x.classList.remove('on'); });
        el.classList.add('on');
        break;
      }
      case 'undoLog':
        Store.undoLog(arg);
        toast('已撤销该条记录');
        break;
      case 'quickLog': quickLogSheet(arg); break;
      case 'prnLog': {
        var pm = Store.getMed(arg);
        Store.addManualLog(arg, new Date(), pm.doseAmount, '按需服用');
        toast('已记录 ' + pm.name);
        break;
      }
      case 'purchase': purchaseSheet(arg); break;
      case 'archive':
        Store.setArchived(arg, true);
        closeSheet();
        toast('已停用，将不再提醒');
        break;
      case 'unarchive':
        Store.setArchived(arg, false);
        toast('已恢复提醒');
        break;
      case 'deleteMed':
        Store.deleteMed(arg);
        closeSheet();
        toast('已删除');
        break;
      case 'addTime': {
        var list = $('#timeList');
        if (list) list.insertAdjacentHTML('beforeend', timeRow('08:00'));
        break;
      }
      case 'delTime': {
        var row = el.closest('.time-row');
        var all = document.querySelectorAll('.time-row');
        if (all.length > 1 && row) row.remove();
        else toast('至少保留一个时间点');
        break;
      }
      case 'toggleWd': el.classList.toggle('on'); break;
      case 'pickColor': {
        Array.prototype.forEach.call(document.querySelectorAll('.sw'), function (x) { x.classList.remove('on'); });
        el.classList.add('on');
        break;
      }
      case 'shiftMonth': {
        var b = Store.parseYmd(month + '-01');
        b.setMonth(b.getMonth() + Number(n));
        month = Store.ymd(new Date(b.getFullYear(), b.getMonth(), 1));
        render();
        break;
      }
      case 'pickDay': daySel = arg; render(); break;
      case 'toggle': {
        var key = arg;
        var patch = {};
        var wasOn = !!Store.state.settings[key];
        patch[key] = !wasOn;
        if (key === 'notify' && !wasOn && 'Notification' in window && Notification.permission !== 'granted') {
          Notification.requestPermission().then(function (perm) {
            if (perm !== 'granted') toast('浏览器未授权通知，将只使用页面内提醒', true);
          }).catch(function () {});
        }
        Store.setSettings(patch);
        if (key === 'theme' || key === 'bigText') applyTheme();
        break;
      }
      case 'setNum': {
        var p2 = {};
        p2[arg] = el.dataset.type === 'str' ? n : Number(n);
        Store.setSettings(p2);
        break;
      }
      case 'nagNow':
        if (!Reminder.nagNow()) toast('当前没有待服用的剂次');
        break;
      case 'testNag':
        if (!Reminder.test()) toast('先添加一种药品');
        break;
      case 'nagTake': {
        var nd = nagState && nagState.dose;
        if (!nd) break;
        Store.takeDose(nd.key, { source: 'app' });
        closeNag();
        var nm = Store.getMed(nd.medId);
        toast('已记录 · 剩余 ' + (nm ? nm.stock : 0) + (nm ? nm.doseUnit : ''));
        setTimeout(afterNag, 700);
        break;
      }
      case 'nagSnooze':
        if (nagState) {
          Store.snooze(nagState.dose.key, 10);
          closeNag();
          toast('10 分钟后再提醒你');
        }
        break;
      case 'nagSkip':
        if (nagState) skipSheet(nagState.dose.key);
        break;
      case 'exportData': doExport(); break;
      case 'importData': $('#importFile').click(); break;
      case 'resetDemo':
        if (confirm('用演示数据覆盖当前内容？')) { Store.resetDemo(); toast('已恢复演示数据'); }
        break;
      case 'clearAll':
        if (confirm('清空所有药品与记录？该操作不可恢复。')) { Store.clearAll(); toast('已清空'); }
        break;
      case 'copyList': doCopyList(); break;
      default: break;
    }
  }

  function afterNag() {
    var p = Store.pendingDoses(Date.now());
    if (p.length) Reminder.tick(true);
  }

  function onSubmit(e) {
    var f = e.target;
    if (!f || !f.id) return;
    e.preventDefault();

    if (f.id === 'medForm') {
      var el = f.elements;
      var name = (el['name'].value || '').trim();
      if (!name) { toast('请填写药品名称'); return; }
      var type = el['type'].value;
      var times = Array.prototype.map.call(f.querySelectorAll('.time-input'), function (i) { return i.value; })
        .filter(function (x) { return /^\d{2}:\d{2}$/.test(x); });
      if (type !== 'prn' && type !== 'hourly' && !times.length) { toast('至少填一个提醒时间'); return; }
      var wds = [];
      Array.prototype.forEach.call(f.querySelectorAll('.wd.on'), function (b) { wds.push(Number(b.dataset.n)); });
      if (type === 'weekly' && !wds.length) { toast('至少选一个星期'); return; }
      var colorEl = f.querySelector('.sw.on');

      var med = {
        id: f.dataset.id || '',
        name: name,
        form: el['form'].value,
        strength: (el['strength'].value || '').trim(),
        purpose: (el['purpose'].value || '').trim(),
        doseAmount: Math.max(0.5, Number(el['doseAmount'].value) || 1),
        doseUnit: (el['doseUnit'].value || '片').trim(),
        food: el['food'].value,
        stock: Math.max(0, Number(el['stock'].value) || 0),
        lowStock: Math.max(0, Number(el['lowStock'].value) || 0),
        expiry: el['expiry'].value,
        notes: (el['notes'].value || '').trim(),
        color: colorEl ? colorEl.dataset.arg : COLORS[0],
        startDate: el['startDate'].value,
        endDate: el['endDate'].value,
        schedule: {
          type: type,
          times: times,
          weekdays: wds,
          intervalDays: Math.max(2, Number(el['intervalDays'].value) || 2),
          everyHours: Math.max(1, Number(el['everyHours'].value) || 8),
          startTime: el['startTime'].value || '08:00'
        },
        archived: false
      };
      Store.upsertMed(med);
      closeSheet();
      toast(f.dataset.id ? '已保存修改' : '已添加，' + (type === 'prn' ? '不设提醒' : '提醒已启动'));
      return;
    }

    if (f.id === 'quickForm') {
      var medId = f.elements['medId'].value;
      var when = f.elements['when'].value;
      var amt = Number(f.elements['amount'].value) || 1;
      if (!when) { toast('请选择时间'); return; }
      Store.addManualLog(medId, new Date(when), amt, (f.elements['note'].value || '').trim());
      closeSheet();
      toast('已补记');
      return;
    }

    if (f.id === 'buyForm') {
      var amt2 = Number(f.elements['amount'].value) || 0;
      if (amt2 <= 0) { toast('数量要大于 0'); return; }
      Store.purchase(f.dataset.id, amt2, (f.elements['note'].value || '').trim());
      closeSheet();
      toast('已入库 ' + amt2);
      return;
    }

    if (f.id === 'skipForm') {
      var reasonEl = f.querySelector('.reason.on');
      Store.skipDose(f.dataset.key, reasonEl ? reasonEl.textContent : '');
      closeSheet();
      closeNag();
      toast('已记为跳过，可随时补记');
    }
  }

  function onChange(e) {
    var t = e.target;
    if (t.id === 'schedType') { syncSchedType(t.value); return; }
    if (t.dataset && t.dataset.set) {
      var key = t.dataset.set;
      var v = t.value;
      if (key === 'catchupHours' || key === 'nagMin') v = Number(v);
      var p = {};
      p[key] = v;
      Store.setSettings(p);
      return;
    }
    if (t.name === 'medId' && t.closest('#quickForm')) {
      var m = Store.getMed(t.value);
      var amt = t.form.elements['amount'];
      if (m && amt) amt.value = m.doseAmount;
    }
  }

  function doExport() {
    try {
      var blob = new Blob([Store.exportJson()], { type: 'application/json' });
      var a = document.createElement('a');
      a.href = URL.createObjectURL(blob);
      a.download = 'med-backup-' + Store.todayStr() + '.json';
      a.click();
      setTimeout(function () { URL.revokeObjectURL(a.href); }, 3000);
      toast('已导出备份文件');
    } catch (err) { toast('导出失败：' + err.message, true); }
  }

  function doCopyList() {
    var lines = ['【购药清单】' + Store.todayStr()];
    Store.purchaseList().forEach(function (x) {
      lines.push('· ' + x.med.name + ' × ' + Store.suggestQty(x.med) + x.med.doseUnit);
    });
    var text = lines.join('\n');
    if (navigator.clipboard) {
      navigator.clipboard.writeText(text).then(function () { toast('购物清单已复制'); }, function () { toast(text); });
    } else { toast('复制失败，可手动截图'); }
  }

  /* ---------- 启动 ---------- */
  function init() {
    var now = new Date();
    month = Store.ymd(new Date(now.getFullYear(), now.getMonth(), 1));
    daySel = Store.ymd(now);
    applyTheme();

    document.addEventListener('click', onClick);
    document.addEventListener('submit', onSubmit);
    document.addEventListener('change', onChange);

    var fileInput = document.createElement('input');
    fileInput.type = 'file';
    fileInput.accept = '.json,application/json';
    fileInput.id = 'importFile';
    fileInput.style.display = 'none';
    fileInput.addEventListener('change', function () {
      var f = fileInput.files[0];
      if (!f) return;
      var r = new FileReader();
      r.onload = function () {
        try { Store.importJson(String(r.result)); toast('导入成功'); }
        catch (err) { toast('导入失败：' + err.message, true); }
      };
      r.readAsText(f);
      fileInput.value = '';
    });
    document.body.appendChild(fileInput);

    Store.subscribe(function () { render(); });
    render();
    Reminder.start();
  }

  return {
    init: init, render: render, toast: toast,
    openNag: openNag, tickNag: tickNag, closeNag: closeNag, isNagOpen: isNagOpen
  };
})();
