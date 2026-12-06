/* Magsin marketing site — navigation, config, live version. */
(function () {
  "use strict";

  var cfg = window.MAGSIN_SITE || {};

  function $(sel, root) {
    return (root || document).querySelector(sel);
  }

  function $all(sel, root) {
    return Array.prototype.slice.call((root || document).querySelectorAll(sel));
  }

  // Replaces the element's own text without dropping its icons.
  function setText(el, value) {
    if (!value) return;
    for (var i = 0; i < el.childNodes.length; i++) {
      var node = el.childNodes[i];
      if (node.nodeType === 3 && node.nodeValue.trim()) {
        node.nodeValue = " " + value + " ";
        return;
      }
    }
    if (!el.children.length) {
      el.textContent = value;
      return;
    }
    el.insertBefore(document.createTextNode(value + " "), el.firstChild);
  }

  /* ---------- sticky header backdrop ---------- */

  var header = document.getElementById("header");
  if (header) {
    var onScroll = function () {
      header.classList.toggle("stuck", window.scrollY > 8);
    };
    onScroll();
    window.addEventListener("scroll", onScroll, { passive: true });
  }

  /* ---------- mobile navigation ---------- */

  var nav = $(".nav");
  var toggle = $(".nav-toggle");
  if (nav && toggle) {
    toggle.addEventListener("click", function () {
      var open = nav.classList.toggle("open");
      toggle.setAttribute("aria-expanded", open ? "true" : "false");
      toggle.setAttribute("aria-label", open ? "بستن منو" : "باز کردن منو");
      document.body.classList.toggle("nav-open", open);
    });
    $all(".nav-links a").forEach(function (a) {
      a.addEventListener("click", function () {
        nav.classList.remove("open");
        document.body.classList.remove("nav-open");
        toggle.setAttribute("aria-expanded", "false");
      });
    });
    window.addEventListener("keydown", function (e) {
      if (e.key === "Escape" && nav.classList.contains("open")) {
        nav.classList.remove("open");
        document.body.classList.remove("nav-open");
        toggle.setAttribute("aria-expanded", "false");
        toggle.focus();
      }
    });
  }

  /* ---------- config values ---------- */

  var fields = {
    version: cfg.version,
    size: cfg.size,
    minAndroid: cfg.minAndroid,
    telegram: cfg.telegram,
    email: cfg.email,
    hours: cfg.hours
  };
  Object.keys(fields).forEach(function (key) {
    if (!fields[key]) return;
    $all('[data-site="' + key + '"]').forEach(function (el) {
      setText(el, fields[key]);
    });
  });

  $all('[data-site="email"]').forEach(function (el) {
    if (el.tagName === "A" && cfg.email) el.href = "mailto:" + cfg.email;
  });

  $all('[data-site="telegram"]').forEach(function (el) {
    if (el.tagName === "A" && cfg.telegram) {
      el.href = cfg.telegramUrl || "https://t.me/" + cfg.telegram.replace(/^@/, "");
    }
  });

  $all("[data-plan]").forEach(function (card) {
    var id = card.getAttribute("data-plan");
    var plan = (cfg.plans || []).filter(function (p) {
      return p.id === id;
    })[0];
    if (!plan) return;
    ["price", "gb", "days"].forEach(function (field) {
      var el = $('[data-plan-field="' + field + '"]', card);
      if (el) setText(el, plan[field]);
    });
  });

  /* ---------- live app version + APK link ---------- */

  function applyApk(url) {
    if (!url) return;
    $all("[data-apk]").forEach(function (a) {
      a.href = url;
      a.removeAttribute("aria-disabled");
    });
  }

  function showApkFallback() {
    $all("[data-apk]").forEach(function (a) {
      if (a.getAttribute("data-apk") !== "primary") return;
      a.href = "support.html";
      setText(a, "از پشتیبانی فایل را بگیرید");
    });
  }

  if (cfg.apkUrl) applyApk(cfg.apkUrl);

  if (window.fetch) {
    fetch("api/magsin/app-version", { headers: { Accept: "application/json" } })
      .then(function (res) {
        return res.ok ? res.json() : null;
      })
      .then(function (data) {
        if (!data) throw new Error("no version payload");
        var name = data.version_name ? "نسخهٔ " + data.version_name : "";
        $all('[data-site="version"]').forEach(function (el) {
          setText(el, name);
        });
        if (data.url) {
          applyApk(data.url);
        } else if (!cfg.apkUrl) {
          showApkFallback();
        }
      })
      .catch(function () {
        if (!cfg.apkUrl) showApkFallback();
      });
  } else if (!cfg.apkUrl) {
    showApkFallback();
  }

  /* ---------- reveal on scroll ---------- */

  var reveals = $all(".reveal");
  if (!("IntersectionObserver" in window) || !reveals.length) {
    reveals.forEach(function (el) {
      el.classList.add("in");
    });
    return;
  }
  var io = new IntersectionObserver(
    function (entries) {
      entries.forEach(function (entry) {
        if (entry.isIntersecting) {
          entry.target.classList.add("in");
          io.unobserve(entry.target);
        }
      });
    },
    { rootMargin: "0px 0px -8% 0px", threshold: 0.08 }
  );
  reveals.forEach(function (el) {
    io.observe(el);
  });
})();
