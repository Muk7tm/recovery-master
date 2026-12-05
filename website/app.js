(function () {
  "use strict";

  var root = document.documentElement;
  root.classList.remove("no-js");
  var reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var $ = function (s, el) { return (el || document).querySelector(s); };
  var $$ = function (s, el) { return Array.prototype.slice.call((el || document).querySelectorAll(s)); };
  var sleep = function (ms) { return new Promise(function (r) { setTimeout(r, ms); }); };
  var fmt = function (n) { return Math.round(n).toLocaleString("en-US"); };
  var clamp = function (v, a, b) { return Math.min(b, Math.max(a, v)); };

  /* ---------- load + reveal ---------- */
  requestAnimationFrame(function () { document.body.classList.add("is-loaded"); });

  $$(".reveal").forEach(function (el) {
    var sibs = $$(":scope > .reveal", el.parentElement);
    var i = sibs.indexOf(el);
    if (i > 0) el.style.setProperty("--d", Math.min(i, 6) * 0.07 + "s");
  });
  var revealIO = new IntersectionObserver(function (entries) {
    entries.forEach(function (e) {
      if (e.isIntersecting) { e.target.classList.add("in"); revealIO.unobserve(e.target); }
    });
  }, { rootMargin: "0px 0px -8% 0px", threshold: 0.08 });
  $$(".reveal").forEach(function (el) { revealIO.observe(el); });

  /* ---------- scroll: progress, nav, parallax, storage ---------- */
  var bar = $(".progress span");
  var nav = $(".nav");
  var phone = $("#phone");
  var log = $(".log");
  var tilt = { x: 0, y: 0 };
  var scrollY = 0;
  var capBars = $$("[data-cap]");
  var capReads = $$("[data-cap-read]");
  var capacity = $("#capacity");

  function paintPhone() {
    if (!phone || reduce || window.innerWidth <= 760) return;
    var py = Math.min(scrollY, 800) * 0.06;
    phone.style.transform = "translateY(" + py + "px) rotateX(" + tilt.y + "deg) rotateY(" + tilt.x + "deg)";
    if (log) log.style.transform = "translateY(" + (-Math.min(scrollY, 800) * 0.12) + "px)";
  }

  function paintStorage() {
    if (!capacity) return;
    var r = capacity.getBoundingClientRect();
    var vh = window.innerHeight;
    var p = reduce ? 1 : clamp((vh * 0.9 - r.top) / (vh * 0.75), 0, 1);
    var total = p * 1.62;
    var a = Math.min(total, 1), b = clamp(total - 1, 0, 1);
    capBars[0].style.width = a * 100 + "%";
    capBars[1].style.width = b * 100 + "%";
    capBars[0].classList.toggle("is-full", a >= 0.999);
    capReads[0].textContent = a.toFixed(2) + " GB";
    capReads[1].textContent = b.toFixed(2) + " GB";
  }

  var ticking = false;
  function onScroll() {
    scrollY = window.scrollY;
    if (ticking) return;
    ticking = true;
    requestAnimationFrame(function () {
      var max = document.documentElement.scrollHeight - window.innerHeight;
      bar.style.transform = "scaleX(" + (max > 0 ? scrollY / max : 0) + ")";
      nav.classList.toggle("is-stuck", scrollY > 8);
      paintPhone();
      paintStorage();
      ticking = false;
    });
  }
  window.addEventListener("scroll", onScroll, { passive: true });
  window.addEventListener("resize", onScroll);
  onScroll();

  var stageEl = $(".hero__stage");
  if (stageEl && !reduce) {
    stageEl.addEventListener("pointermove", function (e) {
      if (e.pointerType !== "mouse") return;
      var r = stageEl.getBoundingClientRect();
      tilt.x = ((e.clientX - r.left) / r.width - 0.5) * 7;
      tilt.y = -((e.clientY - r.top) / r.height - 0.5) * 5;
      paintPhone();
    });
    stageEl.addEventListener("pointerleave", function () { tilt.x = 0; tilt.y = 0; paintPhone(); });
  }

  /* ---------- nav: current section ---------- */
  var links = $$(".nav__links a");
  var navIO = new IntersectionObserver(function (entries) {
    entries.forEach(function (e) {
      if (!e.isIntersecting) return;
      links.forEach(function (a) { a.classList.toggle("is-current", a.getAttribute("href") === "#" + e.target.id); });
    });
  }, { rootMargin: "-45% 0px -50% 0px" });
  links.forEach(function (a) { var s = $(a.getAttribute("href")); if (s) navIO.observe(s); });

  /* ---------- hero phone demo + upload log ---------- */
  var groups = [
    { id: "ph-photos", label: "Photos", from: 3412, total: 5980, ms: 6400, prefix: "IMG_", ext: ".jpg", min: 1.2, max: 6.8 },
    { id: "ph-videos", label: "Videos", from: 0, total: 214, ms: 3600, prefix: "VID_", ext: ".mp4", min: 18, max: 240 },
    { id: "ph-audio", label: "Audio", from: 0, total: 88, ms: 1800, prefix: "AUD_", ext: ".m4a", min: 0.4, max: 9 },
    { id: "ph-wa", label: "WhatsApp files", from: 0, total: 36, ms: 1400, prefix: "WA_", ext: ".crypt15", min: 2, max: 40 }
  ];
  var phase = $("#ph-phase"), pbar = $("#ph-bar"), last = $("#ph-last"), logEl = $("#log");
  var clock = new Date(2026, 11, 5, 14, 2, 11);

  function stamp() {
    clock = new Date(clock.getTime() + 1000 + Math.random() * 3000);
    var p = function (n) { return (n < 10 ? "0" : "") + n; };
    return p(clock.getHours()) + ":" + p(clock.getMinutes()) + ":" + p(clock.getSeconds());
  }
  function logLine(g) {
    if (!logEl) return;
    var n = 20261205 + "_" + (140000 + Math.floor(Math.random() * 9999));
    var name = g.prefix === "WA_" ? "msgstore-" + (Math.floor(Math.random() * 28) + 1) + ".db" + g.ext : g.prefix + n + g.ext;
    var size = g.min + Math.random() * (g.max - g.min);
    var li = document.createElement("li");
    li.innerHTML = '<span class="t">' + stamp() + "</span><span></span><span class=\"ok\">" + size.toFixed(1) + " MB ✓</span>";
    li.children[1].textContent = name;
    logEl.appendChild(li);
    while (logEl.children.length > 8) logEl.removeChild(logEl.firstChild);
  }
  function setRow(g, v) {
    var b = document.getElementById(g.id);
    if (b) b.textContent = fmt(v) + " of " + fmt(g.total);
  }
  function rowState(g, state) {
    var li = document.getElementById(g.id).parentElement;
    li.classList.toggle("is-active", state === "active");
    li.classList.toggle("is-done", state === "done");
  }

  var grandTotal = 1204 + groups.reduce(function (s, g) { return s + g.total; }, 0);
  function updateBar() {
    var done = 1204;
    groups.forEach(function (g) { done += g.cur || 0; });
    pbar.style.width = (done / grandTotal) * 100 + "%";
  }

  async function phoneLoop() {
    for (;;) {
      phase.textContent = "Uploading";
      phase.classList.remove("is-done");
      groups.forEach(function (g) { g.cur = g.from; setRow(g, g.from); rowState(g, ""); });
      updateBar();
      await sleep(900);
      for (var i = 0; i < groups.length; i++) {
        var g = groups[i];
        rowState(g, "active");
        var start = performance.now(), lastLog = 0;
        await new Promise(function (resolve) {
          function frame(now) {
            var t = clamp((now - start) / g.ms, 0, 1);
            var e = 1 - Math.pow(1 - t, 2);
            g.cur = g.from + (g.total - g.from) * e;
            setRow(g, g.cur);
            updateBar();
            if (now - lastLog > 520) { lastLog = now; logLine(g); }
            if (t < 1) requestAnimationFrame(frame); else resolve();
          }
          requestAnimationFrame(frame);
        });
        rowState(g, "done");
      }
      phase.textContent = "Up to date";
      phase.classList.add("is-done");
      last.textContent = "Last finished: just now";
      await sleep(4200);
      last.textContent = "Last finished: Today 14:05";
    }
  }
  if (phase) {
    if (reduce) {
      groups.forEach(function (g) { g.cur = g.total; setRow(g, g.total); rowState(g, "done"); });
      updateBar(); phase.textContent = "Up to date"; phase.classList.add("is-done");
      for (var k = 0; k < 6; k++) logLine(groups[0]);
    } else {
      var heroIO = new IntersectionObserver(function (es) {
        if (es[0].isIntersecting) { heroIO.disconnect(); phoneLoop(); }
      });
      heroIO.observe(phone);
    }
  }

  /* ---------- how it works: scenes ---------- */
  var resumeFiles = ["IMG_20261202_093114.jpg", "IMG_20261202_093120.jpg", "IMG_20261202_181502.jpg", "VID_20261203_201145.mp4", "VID_20261204_120233.mp4", "AUD_20261204_163010.m4a"];

  function runScene(stage, n) {
    stage._run = (stage._run || 0) + 1;
    var token = stage._run;
    var alive = function () { return stage._run === token; };
    if (n === 1) scenePerms(stage, alive);
    if (n === 2) sceneTicks(stage, alive);
    if (n === 3) sceneResume(stage, alive);
  }

  async function scenePerms(stage, alive) {
    var items = $$(".perms li", stage);
    items.forEach(function (li) { li.classList.remove("is-on"); });
    for (var i = 0; i < items.length; i++) {
      await sleep(reduce ? 0 : (i ? 420 : 350));
      if (!alive()) return;
      items[i].classList.add("is-on");
    }
  }

  async function sceneTicks(stage, alive) {
    var wrap = $(".ticks", stage);
    var countEl = $("[data-tick-count]", stage);
    if (!wrap.children.length) {
      for (var i = 0; i < 24; i++) {
        var t = document.createElement("span");
        t.className = "tick";
        if (i % 8 === 0) {
          var l = document.createElement("span");
          l.className = "tick__lbl";
          l.textContent = (8 + i / 4 < 10 ? "0" : "") + (8 + i / 4) + ":00";
          t.appendChild(l);
        }
        wrap.appendChild(t);
      }
    }
    var ticks = $$(".tick", wrap);
    ticks.forEach(function (t) { t.className = "tick"; });
    countEl.textContent = "0";
    for (var j = 0; j < ticks.length; j++) {
      await sleep(reduce ? 0 : 85);
      if (!alive()) return;
      var cls = j === 9 ? "is-boot" : j === 17 ? "is-open" : j === 3 ? "is-up" : "is-on";
      ticks[j].classList.add(cls);
      countEl.textContent = String(j + 1);
    }
  }

  async function sceneResume(stage, alive) {
    var list = $(".queue-list", stage);
    var power = $(".power", stage);
    var foot = $("[data-resume-foot]", stage);
    list.innerHTML = "";
    var rows = resumeFiles.map(function (f) {
      var li = document.createElement("li");
      li.className = "qrow";
      li.innerHTML = '<span class="qrow__fill"></span><span class="qrow__name"></span><span class="qrow__state">Pending</span>';
      li.children[1].textContent = f;
      list.appendChild(li);
      return li;
    });
    foot.textContent = "Saved files stay saved.";
    power.classList.remove("is-on");
    var state = function (li, s) {
      li.classList.toggle("is-up", s === "up");
      li.classList.toggle("is-done", s === "done");
      li.lastChild.textContent = s === "up" ? "Uploading" : s === "done" ? "Saved" : "Pending";
    };
    var upload = async function (li, to, ms) {
      state(li, "up");
      var fill = li.firstChild;
      var start = performance.now();
      var from = parseFloat(fill.style.width) || 0;
      while (alive()) {
        var t = clamp((performance.now() - start) / ms, 0, 1);
        fill.style.width = from + (to - from) * t + "%";
        if (t >= 1) break;
        await sleep(16);
      }
    };
    if (reduce) { rows.forEach(function (r) { state(r, "done"); }); foot.textContent = "All 6 saved. Nothing uploaded twice."; return; }
    await sleep(400);
    for (var i = 0; i < 3; i++) { if (!alive()) return; await upload(rows[i], 100, 520); state(rows[i], "done"); }
    if (!alive()) return;
    await upload(rows[3], 58, 900);
    if (!alive()) return;
    power.classList.add("is-on");
    await sleep(1300);
    if (!alive()) return;
    rows[3].firstChild.style.width = "0%";
    state(rows[3], "");
    power.classList.remove("is-on");
    foot.textContent = "Back on. Carrying on from " + resumeFiles[3] + ".";
    await sleep(700);
    for (var j = 3; j < rows.length; j++) { if (!alive()) return; await upload(rows[j], 100, j === 3 ? 900 : 520); state(rows[j], "done"); }
    if (alive()) foot.textContent = "All 6 saved. Nothing uploaded twice.";
  }

  var stage = $("#stage");
  var steps = $$(".step");
  if (stage) {
    // Phones and tablets get a copy of the scene under each step instead of the sticky stage.
    $$("[data-scene-inline]").forEach(function (slot) {
      var n = slot.getAttribute("data-scene-inline");
      var copy = stage.cloneNode(true);
      copy.removeAttribute("id");
      copy.setAttribute("data-active", n);
      $$(".scene", copy).forEach(function (sc) { if (sc.getAttribute("data-scene") !== n) sc.remove(); });
      slot.appendChild(copy);
      var io = new IntersectionObserver(function (es) {
        es.forEach(function (e) { if (e.isIntersecting && getComputedStyle(slot).display !== "none") runScene(copy, +n); });
      }, { threshold: 0.45 });
      io.observe(copy);
    });

    var current = 0;
    var stepIO = new IntersectionObserver(function (entries) {
      entries.forEach(function (e) {
        if (!e.isIntersecting) return;
        var n = +e.target.getAttribute("data-step");
        steps.forEach(function (s) { s.classList.toggle("is-active", s === e.target); });
        if (n !== current && getComputedStyle($(".how__stage")).display !== "none") {
          current = n;
          stage.setAttribute("data-active", String(n));
          runScene(stage, n);
        }
      });
    }, { rootMargin: "-48% 0px -48% 0px" });
    steps.forEach(function (s) { stepIO.observe(s); });
  }

  /* ---------- upload order sorter ---------- */
  var sorter = $("#sorter");
  var order = { IMG: 0, VID: 1, AUD: 2, WA: 3 };
  var kinds = ["IMG", "IMG", "IMG", "IMG", "IMG", "IMG", "IMG", "IMG", "VID", "VID", "VID", "VID", "VID", "VID", "AUD", "AUD", "AUD", "AUD", "AUD", "WA", "WA", "WA", "WA", "WA"];
  var sizes = { IMG: [0.8, 7], VID: [14, 380], AUD: [0.3, 12], WA: [0.5, 60] };
  var tiles = [];
  var sorterBusy = false;

  function shuffleArr(a) {
    for (var i = a.length - 1; i > 0; i--) { var j = Math.floor(Math.random() * (i + 1)); var t = a[i]; a[i] = a[j]; a[j] = t; }
    return a;
  }
  function sizeLabel(mb) { return mb >= 100 ? Math.round(mb) + " MB" : mb >= 10 ? mb.toFixed(0) + " MB" : mb.toFixed(1) + " MB"; }

  function flip(newOrder) {
    var first = tiles.map(function (t) { return t.getBoundingClientRect(); });
    newOrder.forEach(function (t) { sorter.insertBefore(t, rule); });
    tiles.forEach(function (t, i) {
      var l = t.getBoundingClientRect();
      var dx = first[i].left - l.left, dy = first[i].top - l.top;
      if (!dx && !dy) return;
      t.animate([{ transform: "translate(" + dx + "px," + dy + "px)" }, { transform: "none" }], {
        duration: reduce ? 1 : 750, delay: reduce ? 0 : (newOrder.indexOf(t) % 6) * 22, easing: "cubic-bezier(.16,1,.3,1)", fill: "backwards"
      });
    });
  }
  function sorted() {
    return tiles.slice().sort(function (a, b) {
      return order[a.dataset.kind] - order[b.dataset.kind] || a._mb - b._mb;
    });
  }
  async function playSort(withShuffle) {
    if (sorterBusy) return;
    sorterBusy = true;
    tiles.forEach(function (t) { t.classList.remove("is-done"); });
    if (withShuffle) { flip(shuffleArr(tiles.slice())); await sleep(reduce ? 0 : 850); }
    await sleep(reduce ? 0 : 350);
    var s = sorted();
    flip(s);
    await sleep(reduce ? 0 : 900);
    for (var i = 0; i < s.length; i++) { s[i].classList.add("is-done"); await sleep(reduce ? 0 : 70); }
    sorterBusy = false;
  }

  var rule;
  if (sorter) {
    shuffleArr(kinds.slice()).forEach(function (k) {
      var mb = sizes[k][0] + Math.pow(Math.random(), 2) * (sizes[k][1] - sizes[k][0]);
      var t = document.createElement("div");
      t.className = "tile";
      t.dataset.kind = k;
      t._mb = mb;
      t.title = k === "IMG" ? "Photo" : k === "VID" ? "Video" : k === "AUD" ? "Audio" : "WhatsApp file";
      t.innerHTML = '<span class="tile__type">' + k + '</span><span class="tile__size">' + sizeLabel(mb) + "</span>";
      sorter.appendChild(t);
      tiles.push(t);
    });
    rule = document.createElement("p");
    rule.className = "sorter__rule";
    rule.textContent = "Upload order, left to right";
    sorter.appendChild(rule);
    var sortIO = new IntersectionObserver(function (es) {
      if (es[0].isIntersecting) { sortIO.disconnect(); playSort(false); }
    }, { threshold: 0.5 });
    sortIO.observe(sorter);
    $("#shuffle").addEventListener("click", function () { playSort(true); });
  }

  /* ---------- FAQ: animated open/close ---------- */
  $$(".faq details").forEach(function (d) {
    var s = $("summary", d), body = $(".faq__a", d), anim = null;
    s.addEventListener("click", function (e) {
      if (reduce) return;
      e.preventDefault();
      if (anim) anim.cancel();
      if (!d.open) {
        d.open = true;
        var h = body.scrollHeight;
        anim = body.animate([{ height: "0px", opacity: 0 }, { height: h + "px", opacity: 1 }], { duration: 380, easing: "cubic-bezier(.16,1,.3,1)" });
      } else {
        anim = body.animate([{ height: body.offsetHeight + "px", opacity: 1 }, { height: "0px", opacity: 0 }], { duration: 260, easing: "cubic-bezier(.2,.7,.2,1)" });
        anim.onfinish = function () { d.open = false; anim = null; };
      }
    });
  });
})();
