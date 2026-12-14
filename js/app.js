(() => {
  "use strict";

  /* ------------------------------------------------------------------ data */
  const FB_URL = "https://bookingpanel-10947-default-rtdb.firebaseio.com";
  const MINE_KEY = "mb.bookings.v3";

  const TIMES = [
    { t: "8:10",  end: "8:27",  p: 14,   days: [1, 2, 3, 4, 5], tag: "Ранний сеанс" },
    { t: "9:15",  end: "9:27",  p: 7,    days: [1, 2, 3, 4, 5] },
    { t: "10:15", end: "10:32", p: 10,   days: [1, 2, 3, 4, 5] },
    { t: "11:20", end: "11:37", p: 9,    days: [1, 2, 3, 4, 5], tag: "Низкий спрос" },
    { t: "12:25", end: "12:42", p: 12,   days: [1, 2, 3, 4, 5] },
    { t: "13:30", end: "13:47", p: 11,   days: [1, 2, 3, 4, 5] },
    { t: "14:35", end: "14:52", p: 10.5, days: [1, 2, 3, 5], tag: "Пн · вт · ср · пт" },
    { t: "15:40", end: "15:57", p: 13,   days: [3], tag: "Только среда" }
  ];
  const WD = ["вс", "пн", "вт", "ср", "чт", "пт", "сб"];
  const WD_FULL = ["воскресенье", "понедельник", "вторник", "среда", "четверг", "пятница", "суббота"];
  const WD_GEN = ["воскресенья", "понедельника", "вторника", "среды", "четверга", "пятницы", "субботы"];
  const MONTHS = ["января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря"];
  const MONTHS_S = ["янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек"];
  const DAYS_AHEAD = 21;

  const $ = (s, r = document) => r.querySelector(s);
  const $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const pad = (n) => String(n).padStart(2, "0");
  const iso = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
  const key = (t) => t.replace(":", "");
  const priceFmt = (p) => (Number.isInteger(p) ? String(p) : p.toFixed(1).replace(".", ",")) + " р";
  const mins = (t) => {
    const [h, m] = t.split(":");
    return Number(h) * 60 + Number(m);
  };

  const state = { day: null, time: null, price: null };

  /* ------------------------------------------------------------------ days */
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const days = [];
  for (let i = 0; i < DAYS_AHEAD; i++) {
    const d = new Date(today);
    d.setDate(today.getDate() + i);
    days.push({ d, key: iso(d), wd: d.getDay() });
  }
  const now = new Date();
  const nowMin = now.getHours() * 60 + now.getMinutes();

  const slotsFor = (day) =>
    TIMES.filter((s) => s.days.includes(day.wd)).filter((s) => {
      if (day.key !== iso(today)) return true;
      return mins(s.t) > nowMin;
    });

  const dayObj = (k) => days.find((d) => d.key === k);
  const dateShort = (k) => {
    const o = dayObj(k);
    return o ? `${WD[o.wd]}, ${o.d.getDate()} ${MONTHS_S[o.d.getMonth()]}` : "—";
  };
  const dateLong = (k) => {
    const o = dayObj(k);
    return o ? `${WD_FULL[o.wd]}, ${o.d.getDate()} ${MONTHS[o.d.getMonth()]}` : "—";
  };
  const slotObj = (t) => TIMES.find((s) => s.t === t) || null;

  /* ------------------------------------------------------------------ store */
  function loadMine() {
    try { return JSON.parse(localStorage.getItem(MINE_KEY) || "[]"); } catch { return []; }
  }
  function saveMine(list) {
    try { localStorage.setItem(MINE_KEY, JSON.stringify(list.slice(-60))); } catch { /* private mode */ }
  }
  let mine = loadMine();

  /** reserved = bookings loaded from Firebase + local codes */
  let reserved = {};
  let fbMode = "wait"; // wait | ok | demo
  let fbError = "";

  function reservedAt(date, time) {
    return reserved[date] && reserved[date][key(time)] ? reserved[date][key(time)] : null;
  }
  function mineAt(date, time) {
    return mine.find((b) => b.date === date && b.time === time) || null;
  }
  function slotTaken(date, time) {
    const r = reservedAt(date, time);
    return !!(r && !mineAt(date, time));
  }
  function slotBusy(date, time) {
    const r = reservedAt(date, time);
    const m = mineAt(date, time);
    return !!(r || m);
  }
  function mergeMine() {
    mine.forEach((b) => {
      if (!reserved[b.date]) reserved[b.date] = {};
      const k = key(b.time);
      if (!reserved[b.date][k]) {
        reserved[b.date][k] = { code: b.code, price: b.price, local: true, createdAt: b.createdAt };
      }
    });
  }

  async function fbLoad() {
    fbMode = "wait";
    paintFb();
    try {
      const ctrl = new AbortController();
      const timer = setTimeout(() => ctrl.abort(), 9000);
      const r = await fetch(`${FB_URL}/bookings.json`, { signal: ctrl.signal, cache: "no-store" });
      clearTimeout(timer);
      if (!r.ok) throw new Error(r.status === 401 || r.status === 403 ? "rules" : "http " + r.status);
      const data = await r.json();
      reserved = data && typeof data === "object" ? data : {};
      mergeMine();
      fbMode = "ok";
      fbError = "";
    } catch (e) {
      fbMode = "demo";
      fbError = String(e && e.message === "rules" ? "Правила Firebase закрыты" : "Нет связи с Firebase");
      reserved = {};
      mergeMine();
    }
    paintFb();
  }

  function paintFb() {
    const text = fbMode === "ok" ? "Firebase: онлайн" : fbMode === "demo" ? "Демо-режим · " + (fbError || "без сети") : "Проверяем брони…";
    $$("#fbState, #fbFoot").forEach((el) => {
      el.classList.remove("ok", "off", "wait");
      el.classList.add(fbMode === "ok" ? "ok" : fbMode === "demo" ? "off" : "wait");
      const s = el.querySelector("span");
      if (s) s.textContent = fbMode === "ok" ? "Firebase: онлайн" : fbMode === "demo" ? "Firebase: демо-режим" : "Проверяем брони…";
      el.title = text;
    });
    const badge = $("#fbState");
    if (badge) badge.title = fbMode === "demo" ? fbError : text;
  }

  async function fbCreate(date, time, payload) {
    const url = `${FB_URL}/bookings/${date}/${key(time)}.json`;
    const r = await fetch(url, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload)
    });
    if (!r.ok) throw new Error(r.status === 401 || r.status === 403 ? "rules" : "http " + r.status);
    return r.json();
  }

  async function fbCheck(date, time) {
    const r = await fetch(`${FB_URL}/bookings/${date}/${key(time)}.json`, { cache: "no-store" });
    if (!r.ok) throw new Error(r.status === 401 || r.status === 403 ? "rules" : "http " + r.status);
    return r.json();
  }

  /* ------------------------------------------------------------------ render */
  const daysEl = $("#days");
  const timesEl = $("#times");

  function renderDays() {
    daysEl.innerHTML = days.map(({ d, key: k, wd }) => {
      const open = slotsFor({ key: k, wd, d }).length > 0;
      return `<button class="day${k === iso(today) ? " today" : ""}${state.day === k ? " on" : ""}" data-day="${k}" ${open ? "" : "disabled"} aria-pressed="${state.day === k}">
        <small>${k === iso(today) ? "сегодня" : WD[wd]}</small><b>${d.getDate()}</b><small>${MONTHS_S[d.getMonth()]}</small>
      </button>`;
    }).join("");
  }

  function renderTimes() {
    const o = dayObj(state.day);
    const slots = o ? slotsFor(o) : [];
    if (!slots.length) {
      timesEl.innerHTML = `<p class="tiny" style="grid-column:1/-1">В этот день сеансов нет. Выберите другой день.</p>`;
      $("#dayNote").textContent = "Нет сеансов";
      return;
    }
    const word = slots.length === 1 ? "сеанс" : slots.length < 5 ? "сеанса" : "сеансов";
    $("#dayNote").textContent = `${dateLong(state.day)} · ${slots.length} ${word}`;
    timesEl.innerHTML = slots.map((s) => {
      const taken = slotTaken(state.day, s.t);
      const my = mineAt(state.day, s.t);
      const on = state.time === s.t;
      const cls = my ? "mine" : taken ? "taken" : on ? "on" : "";
      return `<button class="slot ${cls}" data-time="${s.t}" ${taken ? "disabled" : ""} aria-pressed="${on}">
        ${s.tag ? `<span class="tag">${s.tag}</span>` : ""}
        <span class="t">${s.t}</span>
        <span class="w">${s.t}–${s.end}</span>
        <span class="pr"><b>${priceFmt(s.p)}</b><span class="state">${my ? "ваша бронь" : taken ? "занято" : "свободно"}</span></span>
      </button>`;
    }).join("");
  }

  function renderTariffs() {
    const max = Math.max(...TIMES.map((s) => s.p));
    const labels = {
      "8:10": "Ранний сеанс", "9:15": "Стандарт", "10:15": "Стандарт", "11:20": "Пониженный спрос",
      "12:25": "Стандарт", "13:30": "Стандарт", "14:35": "Пн, вт, ср, пт", "15:40": "Только среда"
    };
    $("#tariffsList").innerHTML = `<div class="tscroll">` + TIMES.map((s) => `
      <article class="tar${s.t === "8:10" || s.t === "11:20" ? " hot" : ""}">
        <div class="t">${s.t}</div>
        <div class="d">${s.t}–${s.end}</div>
        <div class="pr">${priceFmt(s.p)}<small>/ сеанс</small></div>
        <span class="tagline">${labels[s.t]}</span>
        <div class="bar"><i style="--w:${Math.round((s.p / max) * 100)}%"></i></div>
      </article>`).join("") + `</div>`;
  }

  function renderWindows() {
    $("#winList").innerHTML = TIMES.map((s) => `
      <div class="win"><b>${s.t}–${s.end}</b><span>${priceFmt(s.p)}</span></div>`).join("");
  }

  function renderPick() {
    const s = state.time ? slotObj(state.time) : null;
    const live = $("#pickLive");
    const empty = $("#pickEmpty");
    const pick = $("#pick");
    if (!s || !state.day) {
      pick.classList.remove("has");
      live.hidden = true;
      empty.hidden = false;
      return;
    }
    pick.classList.add("has");
    live.hidden = false;
    empty.hidden = true;
    $('[data-p="date"]', pick).textContent = dateLong(state.day);
    $('[data-p="time"]', pick).textContent = s.t;
    $('[data-p="window"]', pick).textContent = `с ${s.t} до ${s.end}`;
    $('[data-p="price"]', pick).textContent = priceFmt(s.p);
    $('[data-p="dur"]', pick).textContent = (mins(s.end) - mins(s.t)) + " мин";
  }

  function renderMine() {
    const box = $("#mineList");
    const empty = $("#mineEmpty");
    const list = [...mine].sort((a, b) => (a.date + a.time).localeCompare(b.date + b.time));
    box.innerHTML = list.map((b) => `
      <article class="tk">
        <div class="tk-top"><span>MetroBoophone · pass</span><span>${dateShort(b.date)}</span></div>
        <div class="tk-body">
          <div class="tk-time">${b.time}<span>${priceFmt(b.price || 0)}</span></div>
          <div class="tk-date">${dateLong(b.date)}</div>
          <div class="tk-code">
            <div><small>Код на сеанс</small><b>${b.code}</b></div>
            <button type="button" data-copy="${b.code}">Копировать</button>
          </div>
        </div>
      </article>`).join("");
    empty.hidden = list.length > 0;
  }

  function freeAhead() {
    // first day that still has sessions: today, else the next open day
    for (const d of days) {
      const slots = slotsFor(d);
      if (!slots.length) continue;
      const free = slots.filter((s) => !slotBusy(d.key, s.t)).length;
      return { count: free, today: d.key === iso(today), key: d.key };
    }
    return { count: 0, today: true, key: iso(today) };
  }

  function paintAll() {
    renderDays();
    renderTimes();
    renderPick();
    renderMine();
    const f = freeAhead();
    $("#freeToday").textContent = pad(f.count);
    const fl = $("#freeLabel");
    if (fl) {
      const i = days.findIndex((d) => d.key === f.key);
      fl.textContent = f.today ? "свободно сегодня" : i === 1 ? "свободно завтра" : "свободно " + WD[dayObj(f.key).wd];
    }
  }

  /* ------------------------------------------------------------------ modal */
  const modal = $("#modal");
  const mBody = $("#mBody");
  let lastFocus = null;
  let paying = false;

  function openModal(html) {
    lastFocus = document.activeElement;
    mBody.innerHTML = html;
    modal.classList.add("on");
    modal.setAttribute("aria-hidden", "false");
    document.documentElement.classList.add("lock");
    const focusable = modal.querySelector("button, a, [tabindex]");
    if (focusable) focusable.focus({ preventScroll: true });
  }
  function closeModal() {
    if (paying) return;
    modal.classList.remove("on");
    modal.setAttribute("aria-hidden", "true");
    if (!menu.classList.contains("on")) document.documentElement.classList.remove("lock");
    if (lastFocus && lastFocus.focus) lastFocus.focus({ preventScroll: true });
  }

  function slotCardHTML(s) {
    const o = dayObj(state.day);
    return `
      <div class="m-slot">
        <div class="m-cal"><b>${o.d.getDate()}</b><small>${MONTHS_S[o.d.getMonth()]}</small></div>
        <div>
          <div class="d">${dateLong(state.day)}</div>
          <div class="t">${s.t}</div>
          <div class="w">${s.t}–${s.end} · 1 устройство</div>
        </div>
      </div>`;
  }

  function showConfirm() {
    const s = slotObj(state.time);
    if (!s) return;
    openModal(`
      <p class="m-kick">Шаг 1 из 2 · подтверждение</p>
      <h2 class="m-title" id="mTitle">Ваш сеанс</h2>
      ${slotCardHTML(s)}
      <dl class="m-rows">
        <div><dt>Устройство</dt><dd>1 шт. · только ваше</dd></div>
        <div><dt>Тариф</dt><dd>${priceFmt(s.p)}</dd></div>
        <div><dt>Код</dt><dd>8 цифр после оплаты</dd></div>
      </dl>
      <div class="m-pay">
        <div class="tot"><small>К оплате</small><b>${priceFmt(s.p)}</b></div>
        <button class="btn r" type="button" id="doPay">Оплатить ${priceFmt(s.p)} →</button>
      </div>
      <p class="m-note">Оплата демонстрационная: карта не нужна, деньги не списываются.<br>Код будет действовать только на этот сеанс.</p>
    `);
    $("#doPay").addEventListener("click", pay);
  }

  async function pay() {
    if (paying) return;
    const s = slotObj(state.time);
    if (!s) return;
    paying = true;
    openModal(`
      <p class="m-kick">Шаг 2 из 2 · оплата</p>
      <h2 class="m-title" id="mTitle">Секунду…</h2>
      <div class="m-busy"><div class="spinner"></div><p>Бронируем устройство</p></div>
    `);

    const code = String(Math.floor(10000000 + Math.random() * 90000000));
    const payload = {
      code,
      date: state.day,
      time: s.t,
      end: s.end,
      price: s.p,
      createdAt: Date.now(),
      status: "paid"
    };

    let stored = "cloud";
    try {
      const exists = await fbCheck(state.day, s.t);
      if (exists) throw new Error("busy");
      await fbCreate(state.day, s.t, payload);
    } catch (e) {
      if (e.message === "busy") {
        paying = false;
        await fbLoad();
        paintAll();
        showError("Это время только что заняли", "Выберите другой сеанс — на каждое время у нас одно устройство.");
        return;
      }
      stored = "local";
      if (!reserved[state.day]) reserved[state.day] = {};
      reserved[state.day][key(s.t)] = payload;
    }

    const entry = { date: state.day, time: s.t, code, price: s.p, createdAt: payload.createdAt };
    mine = mine.filter((b) => !(b.date === entry.date && b.time === entry.time));
    mine.push(entry);
    saveMine(mine);
    if (!reserved[state.day]) reserved[state.day] = {};
    reserved[state.day][key(s.t)] = payload;
    fbMode = stored === "cloud" ? "ok" : "demo";
    paintFb();
    paintAll();
    paying = false;
    showSuccess(entry, stored);
    burst();
  }

  function showError(title, sub) {
    openModal(`
      <p class="m-kick">Не получилось</p>
      <h2 class="m-title" id="mTitle">${title}</h2>
      <p class="p" style="max-width:none">${sub}</p>
      <button class="btn k wide" type="button" data-close>Выбрать другое время</button>
    `);
  }

  function showSuccess(entry, stored) {
    const o = dayObj(entry.date);
    const digits = entry.code.split("");
    openModal(`
      <div class="m-done">
        <p class="m-kick">Оплачено · ${stored === "cloud" ? "Firebase" : "локально"}</p>
        <div class="done-ico"><svg viewBox="0 0 24 24"><path d="M4 12.5l5 5L20 6.5"/></svg></div>
        <h3 id="mTitle">Забронировано!</h3>
        <p class="sub">${dateLong(entry.date)} · ${entry.time}–${slotObj(entry.time) ? slotObj(entry.time).end : ""}</p>
        <p class="code-lbl">Код для администратора</p>
        <div class="code-box" id="codeBox">${digits.map((d, i) => `<span>${d}</span>${i === 3 ? '<span class="sep">·</span>' : ""}`).join("")}</div>
        <button class="copy" type="button" id="copyCode">Копировать код</button>
        <dl class="m-rows">
          <div><dt>Дата</dt><dd>${o.d.getDate()} ${MONTHS[o.d.getMonth()]}</dd></div>
          <div><dt>Сеанс</dt><dd>${entry.time}–${slotObj(entry.time) ? slotObj(entry.time).end : ""}</dd></div>
          <div><dt>Оплата</dt><dd>${priceFmt(entry.price)}</dd></div>
          <div><dt>Устройство</dt><dd>1 шт.</dd></div>
        </dl>
        ${stored === "local" ? `<div class="code-warn"><span>⚠</span><span>Firebase не принял запись. Приложение админа не увидит этот код, пока не открыты правила базы. Код сохранён в этом браузере.</span></div>` : `<div class="code-warn"><span>✓</span><span>Код уже в Firebase. Введите его в приложении администратора в начале сеанса. Он действует один раз и только на это время.</span></div>`}
        <button class="btn r wide" type="button" data-close>Готово</button>
      </div>
    `);
    $("#copyCode").addEventListener("click", (e) => copy(e.currentTarget, entry.code));
    $("#codeBox").addEventListener("click", () => {});
  }

  function burst() {
    const box = $("#confetti");
    const colors = ["#FF3B4E", "#FFB627", "#FF7EB6", "#8B5CF6", "#22D3EE", "#34D399"];
    for (let i = 0; i < 46; i++) {
      const el = document.createElement("i");
      el.style.left = Math.random() * 100 + "vw";
      el.style.background = colors[i % colors.length];
      el.style.animationDuration = 1.9 + Math.random() * 1.8 + "s";
      el.style.animationDelay = Math.random() * 0.3 + "s";
      el.style.setProperty("--dx", (Math.random() * 180 - 90) + "px");
      el.style.setProperty("--rot", (Math.random() * 900 - 450) + "deg");
      el.style.width = 6 + Math.random() * 7 + "px";
      el.style.height = 10 + Math.random() * 10 + "px";
      box.appendChild(el);
    }
    setTimeout(() => (box.innerHTML = ""), 4200);
  }

  async function copy(btn, text) {
    try {
      await navigator.clipboard.writeText(text);
      toast("Код скопирован");
      btn.textContent = "Скопировано ✓";
      setTimeout(() => (btn.textContent = "Копировать код"), 1800);
    } catch {
      toast("Код: " + text);
    }
  }

  /* ------------------------------------------------------------------ events */
  daysEl.addEventListener("click", (e) => {
    const b = e.target.closest("[data-day]");
    if (!b || b.disabled) return;
    state.day = b.dataset.day;
    if (state.time) {
      const o = dayObj(state.day);
      const ok = slotsFor(o).some((s) => s.t === state.time);
      if (!ok) state.time = null;
    }
    renderDays();
    renderTimes();
    renderPick();
  });

  timesEl.addEventListener("click", (e) => {
    const b = e.target.closest("[data-time]");
    if (!b || b.disabled) return;
    if (mineAt(state.day, b.dataset.time)) {
      const m = mineAt(state.day, b.dataset.time);
      showOwnCode(m);
      return;
    }
    state.time = b.dataset.time;
    renderTimes();
    renderPick();
    if (innerWidth < 980) {
      const pick = $("#pick");
      setTimeout(() => pick.scrollIntoView({ behavior: "smooth", block: "center" }), 80);
    }
  });

  $("#pick").addEventListener("click", (e) => {
    if (e.target.closest("#payOpen")) {
      if (!state.time) { toast("Сначала выберите время"); return; }
      showConfirm();
    }
  });

  function showOwnCode(b) {
    openModal(`
      <p class="m-kick">Ваша бронь</p>
      <h2 class="m-title" id="mTitle">Код на сеанс</h2>
      <div class="m-slot">
        <div class="m-cal"><b>${dayObj(b.date).d.getDate()}</b><small>${MONTHS_S[dayObj(b.date).d.getMonth()]}</small></div>
        <div><div class="d">${dateLong(b.date)}</div><div class="t">${b.time}</div><div class="w">${b.time}–${slotObj(b.time).end}</div></div>
      </div>
      <p class="code-lbl">Код для администратора</p>
      <div class="code-box">${b.code.split("").map((d, i) => `<span>${d}</span>${i === 3 ? '<span class="sep">·</span>' : ""}`).join("")}</div>
      <button class="copy" type="button" id="c2">Копировать код</button>
      <div class="code-warn"><span>✓</span><span>Код действует только на этот сеанс и только один раз.</span></div>
      <button class="btn k wide" type="button" data-close>Закрыть</button>
    `);
    $("#c2").addEventListener("click", (e) => copy(e.currentTarget, b.code));
  }

  $("#mineList").addEventListener("click", (e) => {
    const b = e.target.closest("[data-copy]");
    if (b) copy(b, b.dataset.copy);
  });

  modal.addEventListener("click", (e) => {
    if (e.target.closest("[data-close]") || e.target.classList.contains("modal-bg")) closeModal();
  });
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape") { closeModal(); closeMenu(); }
  });

  /* ------------------------------------------------------------------ nav */
  const menu = $("#menu");
  function openMenu() {
    menu.classList.add("on");
    menu.setAttribute("aria-hidden", "false");
    $("#menuBtn").setAttribute("aria-expanded", "true");
    document.documentElement.classList.add("lock");
  }
  function closeMenu() {
    menu.classList.remove("on");
    menu.setAttribute("aria-hidden", "true");
    $("#menuBtn").setAttribute("aria-expanded", "false");
    if (!modal.classList.contains("on")) document.documentElement.classList.remove("lock");
  }
  $("#menuBtn").addEventListener("click", openMenu);
  $("#menuClose").addEventListener("click", closeMenu);
  $$("#menu nav a").forEach((a) => a.addEventListener("click", closeMenu));

  const railBtns = $$("#rail button");
  railBtns.forEach((b) => b.addEventListener("click", () => {
    const el = document.getElementById(b.dataset.r);
    if (el) el.scrollIntoView({ behavior: "smooth" });
  }));

  const hdr = $("#hdr");
  const navLinks = $$("[data-nav]");
  const sectionIds = ["book", "tariffs", "how", "mine"];
  let ticking = false;
  function onScroll() {
    if (ticking) return;
    ticking = true;
    requestAnimationFrame(() => {
      hdr.classList.toggle("scrolled", scrollY > 30);
      let active = null;
      sectionIds.forEach((id) => {
        const el = document.getElementById(id);
        if (el && el.getBoundingClientRect().top < innerHeight * 0.45) active = id;
      });
      railBtns.forEach((b) => b.classList.toggle("on", b.dataset.r === active));
      navLinks.forEach((a) => a.classList.toggle("on", a.dataset.nav === active));
      ticking = false;
    });
  }
  addEventListener("scroll", onScroll, { passive: true });

  /* theme + reveal */
  if ("IntersectionObserver" in window) {
    const themeIO = new IntersectionObserver((entries) => {
      entries.forEach((en) => {
        if (en.isIntersecting && en.target.dataset.theme) {
          document.body.dataset.theme = en.target.dataset.theme;
        }
      });
    }, { rootMargin: "-45% 0px -45% 0px", threshold: 0 });
    $$(".sc[data-theme]").forEach((s) => themeIO.observe(s));

    const revIO = new IntersectionObserver((entries) => {
      entries.forEach((en) => {
        if (en.isIntersecting) {
          en.target.classList.add("in");
          revIO.unobserve(en.target);
        }
      });
    }, { rootMargin: "0px 0px -8% 0px", threshold: 0.06 });
    $$("[data-rev]").forEach((el) => revIO.observe(el));
  } else {
    $$("[data-rev]").forEach((el) => el.classList.add("in"));
  }

  function toast(msg) {
    const t = $("#toast");
    t.textContent = msg;
    t.classList.add("on");
    clearTimeout(toast._id);
    toast._id = setTimeout(() => t.classList.remove("on"), 2600);
  }

  /* ------------------------------------------------------------------ boot */
  renderDays();
  state.day = days.find((d) => slotsFor(d).length)?.key || days[0].key;
  renderTariffs();
  renderWindows();
  paintAll();
  paintFb();
  onScroll();

  fbLoad().then(() => {
    paintAll();
    if (fbMode === "demo") console.warn("[MetroBoophone] Firebase:", fbError);
  });

  setInterval(() => {
    if (document.hidden) return;
    fbLoad().then(paintAll);
  }, 60000);
  document.addEventListener("visibilitychange", () => {
    if (!document.hidden) fbLoad().then(paintAll);
  });

  const load = $("#load");
  const finish = () => setTimeout(() => load.classList.add("off"), 350);
  if (document.readyState === "complete") finish();
  else addEventListener("load", finish);
  setTimeout(() => load.classList.add("off"), 2600);
})();
