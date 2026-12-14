(() => {
  "use strict";

  const $ = (s, r = document) => r.querySelector(s);
  const $$ = (s, r = document) => [...r.querySelectorAll(s)];

  const TIMES = [
    { t: "8:10",  p: 14,   days: [1, 2, 3, 4, 5], tag: "Ранний сеанс" },
    { t: "9:15",  p: 7,    days: [1, 2, 3, 4, 5] },
    { t: "10:15", p: 10,   days: [1, 2, 3, 4, 5] },
    { t: "11:20", p: 9,    days: [1, 2, 3, 4, 5], tag: "Пониженный спрос", low: true },
    { t: "12:25", p: 12,   days: [1, 2, 3, 4, 5] },
    { t: "13:30", p: 11,   days: [1, 2, 3, 4, 5] },
    { t: "14:35", p: 10.5, days: [1, 2, 3, 5] },
    { t: "15:40", p: 13,   days: [3] }
  ];

  const WD = ["вс", "пн", "вт", "ср", "чт", "пт", "сб"];
  const WD_FULL = ["воскресенье", "понедельник", "вторник", "среда", "четверг", "пятница", "суббота"];
  const MONTHS = ["янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек"];
  const SEAT_COUNT = 8;
  const STORE = "mb.bookings.v1";

  const fmtPrice = (p) => (Number.isInteger(p) ? String(p) : p.toFixed(1).replace(".", ",")) + " р";
  const iso = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
  const seed = (s) => {
    let h = 2166136261;
    for (let i = 0; i < s.length; i++) h = (h ^ s.charCodeAt(i)) * 16777619 >>> 0;
    return h;
  };

  const state = { day: null, slot: null, seat: null, code: null };

  /* ---------- days ---------- */
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const days = [];
  for (let i = 0; i < 7; i++) {
    const d = new Date(today);
    d.setDate(today.getDate() + i);
    days.push({ d, key: iso(d), wd: d.getDay() });
  }
  const slotsFor = (wd) => TIMES.filter((s) => s.days.includes(wd));

  /* ---------- bookings store ---------- */
  function loadBookings() {
    try { return JSON.parse(localStorage.getItem(STORE) || "[]"); } catch { return []; }
  }
  function saveBooking(b) {
    try {
      const all = loadBookings();
      all.push(b);
      localStorage.setItem(STORE, JSON.stringify(all.slice(-30)));
    } catch { /* demo mode: storage can be blocked */ }
  }
  const myBookings = loadBookings();

  function takenSeats(dayKey, time) {
    const out = new Set();
    for (let n = 1; n <= SEAT_COUNT; n++) {
      const h = seed(`${dayKey}|${time}|${n}`) % 100;
      if (h < 27) out.add(n);
    }
    if (out.size > SEAT_COUNT - 3) {
      for (let n = 1; n <= SEAT_COUNT && out.size > SEAT_COUNT - 3; n++) out.delete(n);
    }
    myBookings.forEach((b) => {
      if (b.date === dayKey && b.time === time) out.delete(b.seat);
    });
    return out;
  }
  const mySeatHere = (dayKey, time, n) => myBookings.some((b) => b.date === dayKey && b.time === time && b.seat === n);

  /* ---------- render: days ---------- */
  const daysEl = $("#days");
  daysEl.innerHTML = days.map(({ d, key, wd }) => {
    const open = slotsFor(wd).length > 0;
    return `<button class="day" data-day="${key}" ${open ? "" : "disabled"}>
      <small>${WD[wd]}</small><b>${d.getDate()}</b><small>${MONTHS[d.getMonth()]}</small>
    </button>`;
  }).join("");

  const firstOpen = days.find(({ wd }) => slotsFor(wd).length) || days[0];
  state.day = firstOpen.key;

  function dayObj(key) { return days.find((d) => d.key === key); }
  function dayLabel(key, long = false) {
    const o = dayObj(key);
    if (!o) return "—";
    return `${WD[o.wd]}, ${o.d.getDate()} ${MONTHS[o.d.getMonth()]}${long ? " · " + WD_FULL[o.wd] : ""}`;
  }

  function markDay() {
    $$(".day", daysEl).forEach((b) => b.classList.toggle("on", b.dataset.day === state.day));
    const o = dayObj(state.day);
    const open = o ? slotsFor(o.wd).length : 0;
    $("#dayNote").textContent = open
      ? `${WD_FULL[o.wd]}: ${open} ${open === 1 ? "сеанс" : open < 5 ? "сеанса" : "сеансов"}`
      : "В этот день сеансов нет.";
  }

  /* ---------- render: times ---------- */
  const timesEl = $("#times");
  function markTimes() {
    const wd = dayObj(state.day).wd;
    timesEl.innerHTML = TIMES.map((s) => {
      const open = s.days.includes(wd);
      const free = open ? SEAT_COUNT - takenSeats(state.day, s.t).size : 0;
      const on = state.slot === s.t && open;
      const badge = !open ? `<span class="bt">нет</span>`
        : s.tag ? `<span class="bt${s.low ? " low" : ""}">${s.tag}</span>`
        : `<span class="bt ghost" aria-hidden="true">сеанс</span>`;
      return `<button class="slot${on ? " on" : ""}${open ? "" : " off"}" data-time="${s.t}" ${open ? "" : "disabled"} aria-pressed="${on}">
        ${badge}
        <span class="t">${s.t}</span>
        <span class="d">${dayLabelShort(s)}</span>
        <span class="pr">${fmtPrice(s.p)} <span>· свободно ${free}</span></span>
      </button>`;
    }).join("");
  }
  function dayLabelShort(s) {
    if (s.t === "15:40") return "только среда";
    if (s.t === "14:35") return "пн · вт · ср · пт";
    return "пн–пт";
  }

  /* ---------- render: tariffs ---------- */
  const LABELS = {
    "8:10": "Ранний сеанс",
    "9:15": "Стандарт",
    "10:15": "Стандарт",
    "11:20": "Пониженный спрос",
    "12:25": "Стандарт",
    "13:30": "Стандарт",
    "14:35": "Пн, вт, ср, пт",
    "15:40": "Только среда"
  };
  $("#tariffsList").innerHTML = TIMES.map((s) => `
    <div class="tar${s.t === "8:10" || s.t === "11:20" ? " hot" : ""}">
      <span class="t">${s.t}</span>
      <span class="d">${dayLabelShort(s)}</span>
      <span class="pr">${fmtPrice(s.p)}</span>
      <span class="tagline">${LABELS[s.t]}</span>
    </div>`).join("");

  /* ---------- render: seats ---------- */
  const seatGrid = $("#seatGrid");
  function markSeats() {
    if (!state.day || !state.slot) {
      seatGrid.innerHTML = `<p class="tiny" style="grid-column:1/-1;margin:0;padding:1.4rem .4rem">Сначала выберите день и время.</p>`;
      return;
    }
    const taken = takenSeats(state.day, state.slot);
    seatGrid.innerHTML = Array.from({ length: SEAT_COUNT }, (_, i) => {
      const n = i + 1;
      const isTaken = taken.has(n);
      const mine = mySeatHere(state.day, state.slot, n);
      const on = state.seat === n;
      const cls = mine ? "mine" : isTaken ? "taken" : on ? "on" : "";
      return `<button class="seat ${cls}" data-seat="${n}" ${isTaken ? "disabled" : ""} aria-pressed="${on}">
        <svg viewBox="0 0 24 24" aria-hidden="true"><rect x="6" y="2.5" width="12" height="19" rx="3.2"/><path d="M10 5.4h4"/><circle cx="12" cy="18.1" r="1.1"/></svg>
        <span class="n">${String(n).padStart(2, "0")}</span>
        <span class="s">${mine ? "ваша бронь" : isTaken ? "занято" : "свободно"}</span>
      </button>`;
    }).join("");
  }

  /* ---------- summary ---------- */
  function currentSlot() { return TIMES.find((s) => s.t === state.slot) || null; }

  function resetTicket() {
    if (state.code) {
      state.code = null;
      $("#tCode").textContent = "— — — —";
      $("#ticket").classList.remove("done");
    }
  }

  function update() {
    markDay();
    markTimes();
    markSeats();
    const slot = currentSlot();
    const dateText = state.day ? dayLabel(state.day, true) : "—";
    const timeText = slot ? slot.t : "—";
    const seatText = state.seat ? `Место ${String(state.seat).padStart(2, "0")}` : "—";
    const priceText = slot ? fmtPrice(slot.p) : "—";

    $$('[data-b="date"]').forEach((e) => (e.textContent = dateText));
    $$('[data-b="time"]').forEach((e) => (e.textContent = timeText));
    $$('[data-b="seat"]').forEach((e) => (e.textContent = seatText));
    $$('[data-b="price"]').forEach((e) => (e.textContent = priceText));
    $$('[data-b="barLine"]').forEach((e) => {
      e.textContent = slot && state.seat
        ? `${dayLabel(state.day)} · ${slot.t} · место ${String(state.seat).padStart(2, "0")}`
        : slot ? `${dayLabel(state.day)} · ${slot.t}` : "Выберите сеанс";
    });

    const ready = !!(slot && state.seat);
    $("#bar").classList.toggle("on", !!(slot || state.seat));
    $("#payBtn").disabled = !ready;
    $("#payHint").textContent = ready
      ? "Демо-оплата: введите любые данные. Деньги не списываются."
      : "Выберите сеанс и место выше, затем оплатите.";
    $("#toSeats").href = "#seats";
  }

  /* ---------- events ---------- */
  daysEl.addEventListener("click", (e) => {
    const b = e.target.closest("[data-day]");
    if (!b) return;
    state.day = b.dataset.day;
    if (state.slot) {
      const wd = dayObj(state.day).wd;
      if (!currentSlot() || !currentSlot().days.includes(wd)) state.slot = null;
    }
    state.seat = null;
    resetTicket();
    update();
  });

  timesEl.addEventListener("click", (e) => {
    const b = e.target.closest("[data-time]");
    if (!b) return;
    state.slot = b.dataset.time;
    state.seat = null;
    resetTicket();
    update();
  });

  seatGrid.addEventListener("click", (e) => {
    const b = e.target.closest("[data-seat]");
    if (!b) return;
    state.seat = Number(b.dataset.seat);
    resetTicket();
    update();
    if (innerWidth < 1100) {
      $("#bar").scrollIntoView({ block: "nearest", behavior: "smooth" });
    }
  });

  $("#toSeats").addEventListener("click", (e) => {
    if (!state.slot) {
      e.preventDefault();
      toast("Сначала выберите время сеанса");
      $("#book").scrollIntoView({ behavior: "smooth" });
    }
  });

  function toast(msg) {
    const t = $("#toast");
    t.textContent = msg;
    t.classList.add("on");
    clearTimeout(toast._id);
    toast._id = setTimeout(() => t.classList.remove("on"), 2600);
  }

  /* ---------- payment demo ---------- */
  const fCard = $("#fCard"), fExp = $("#fExp"), fName = $("#fName"), fCvc = $("#fCvc");
  fCard.addEventListener("input", () => {
    const v = fCard.value.replace(/\D/g, "").slice(0, 16);
    fCard.value = v.replace(/(.{4})/g, "$1 ").trim();
    $("#dcNum").textContent = (v.padEnd(16, "•").match(/.{4}/g) || []).join(" ");
    fCard.classList.remove("bad");
  });
  fExp.addEventListener("input", () => {
    const v = fExp.value.replace(/\D/g, "").slice(0, 4);
    fExp.value = v.length > 2 ? v.slice(0, 2) + "/" + v.slice(2) : v;
    $("#dcExp").textContent = fExp.value ? fExp.value.padEnd(5, "•") : "••/••";
  });
  fCvc.addEventListener("input", () => {
    fCvc.value = fCvc.value.replace(/\D/g, "").slice(0, 3);
  });
  fName.addEventListener("input", () => {
    $("#dcName").textContent = fName.value.trim().toUpperCase() || "METROBOOPHONE";
  });

  $("#payForm").addEventListener("submit", (e) => {
    e.preventDefault();
    const slot = currentSlot();
    if (!slot || !state.seat) {
      toast("Выберите сеанс и место");
      return;
    }
    const need = [fName, fCard, fExp, fCvc];
    let bad = null;
    need.forEach((f) => {
      const empty = !f.value.trim();
      f.classList.toggle("bad", empty);
      if (empty && !bad) bad = f;
    });
    if (bad) {
      toast("Заполните поля карты");
      bad.focus();
      return;
    }
    if (fCard.value.replace(/\D/g, "").length < 16) {
      fCard.classList.add("bad");
      toast("В номере карты нужно 16 цифр");
      fCard.focus();
      return;
    }

    const btn = $("#payBtn");
    btn.classList.add("busy");
    btn.textContent = "Оплачиваем…";

    setTimeout(() => {
      const code = "MB-" + String(Math.floor(1000 + Math.random() * 9000));
      state.code = code;
      saveBooking({ date: state.day, time: slot.t, seat: state.seat, code, price: slot.p, name: fName.value.trim() });

      $("#tCode").textContent = code;
      $("#ticket").classList.add("done");
      $$('[data-b="date"]').forEach((el) => {
        if (el.closest(".t-grid")) el.textContent = dayLabel(state.day);
      });
      btn.textContent = "Оплатить сеанс";
      btn.classList.remove("busy");
      toast(`Сеанс забронирован · ${code}`);
      const t = $("#ticket");
      t.scrollIntoView({ behavior: "smooth", block: "center" });
      markSeats();
    }, 1000);
  });

  /* ---------- nav: menu, rail, scroll ---------- */
  const menu = $("#menu");
  $("#menuBtn").addEventListener("click", () => {
    menu.classList.add("on");
    menu.setAttribute("aria-hidden", "false");
    $("#menuBtn").setAttribute("aria-expanded", "true");
    document.body.style.overflow = "hidden";
  });
  function closeMenu() {
    menu.classList.remove("on");
    menu.setAttribute("aria-hidden", "true");
    $("#menuBtn").setAttribute("aria-expanded", "false");
    document.body.style.overflow = "";
  }
  $("#menuClose").addEventListener("click", closeMenu);
  $$("#menu nav a").forEach((a) => a.addEventListener("click", closeMenu));

  const sections = ["book", "tariffs", "seats", "pay"];
  const railBtns = $$("#rail button");
  railBtns.forEach((b) => b.addEventListener("click", () => {
    document.getElementById(b.dataset.r).scrollIntoView({ behavior: "smooth" });
  }));

  const hdr = $("#hdr");
  const onScroll = () => {
    hdr.classList.toggle("scrolled", scrollY > 40);
    let active = null;
    sections.forEach((id) => {
      const el = document.getElementById(id);
      if (el.getBoundingClientRect().top < innerHeight * 0.45) active = id;
    });
    railBtns.forEach((b) => b.classList.toggle("on", b.dataset.r === active));
  };
  addEventListener("scroll", onScroll, { passive: true });

  /* reveal */
  if ("IntersectionObserver" in window) {
    const io = new IntersectionObserver((entries) => {
      entries.forEach((en) => {
        if (en.isIntersecting) {
          en.target.classList.add("in");
          io.unobserve(en.target);
        }
      });
    }, { rootMargin: "0px 0px -8% 0px", threshold: 0.08 });
    $$("[data-rev]").forEach((el) => io.observe(el));
  } else {
    $$("[data-rev]").forEach((el) => el.classList.add("in"));
  }

  update();
  onScroll();
})();
