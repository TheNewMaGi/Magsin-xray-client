/* Magsin admin panel — vanilla JS, no build step. */

(function () {
  "use strict";

  var API = "/api/magsin/admin";
  var TOKEN_KEY = "magsin_admin_token";
  var PANE_KEY = "magsin_admin_pane";
  var PANES = ["stats", "users", "settings"];

  var state = {
    token: sessionStorage.getItem(TOKEN_KEY) || "",
    pane: sessionStorage.getItem(PANE_KEY) || "stats",
    meta: null,
    metaAt: null,
    stats: null,
    statsAt: null,
    users: [],
    usersLoaded: false,
    total: 0,
    filter: "",
    bulkRows: [],
  };

  var $ = function (id) {
    return document.getElementById(id);
  };

  // --- formatting ---------------------------------------------------------

  var FA_DIGITS = "۰۱۲۳۴۵۶۷۸۹";

  function fa(value) {
    return String(value).replace(/[0-9]/g, function (d) {
      return FA_DIGITS.charAt(Number(d));
    });
  }

  var numberFormat = new Intl.NumberFormat("fa-IR");
  var dateFormat = new Intl.DateTimeFormat("fa-IR", {
    year: "numeric",
    month: "short",
    day: "numeric",
  });
  var fullDateFormat = new Intl.DateTimeFormat("fa-IR", { dateStyle: "full" });
  var timeFormat = new Intl.DateTimeFormat("fa-IR", { hour: "2-digit", minute: "2-digit" });

  function formatBytes(bytes) {
    var n = Number(bytes);
    if (!isFinite(n)) return "—";
    if (n <= 0) return "۰";
    var units = ["B", "KB", "MB", "GB", "TB"];
    var i = 0;
    while (n >= 1024 && i < units.length - 1) {
      n /= 1024;
      i++;
    }
    var text = n >= 100 || i === 0 ? Math.round(n).toString() : n.toFixed(1);
    return fa(text.replace(/\.0$/, "")) + " " + units[i];
  }

  function formatDate(iso) {
    if (!iso) return "∞";
    var d = new Date(String(iso).replace(" ", "T"));
    if (isNaN(d.getTime())) return "—";
    return fa(dateFormat.format(d));
  }

  function daysLeft(iso) {
    if (!iso) return null;
    var d = new Date(String(iso).replace(" ", "T"));
    if (isNaN(d.getTime())) return null;
    return Math.ceil((d.getTime() - Date.now()) / 86400000);
  }

  function randomString(alphabet, length) {
    var out = "";
    var bytes = new Uint8Array(length);
    crypto.getRandomValues(bytes);
    for (var i = 0; i < length; i++) out += alphabet.charAt(bytes[i] % alphabet.length);
    return out;
  }

  var USERNAME_ALPHABET = "abcdefghijkmnpqrstuvwxyz23456789";
  var PASSWORD_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%^&*";

  // --- ui helpers ---------------------------------------------------------

  var toastTimer = null;

  function toast(message, bad) {
    var el = $("toast");
    el.textContent = message;
    el.classList.toggle("bad", !!bad);
    el.classList.remove("hidden");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      el.classList.add("hidden");
    }, 3600);
  }

  function showError(id, message) {
    var el = $(id);
    el.textContent = message || "";
    el.classList.toggle("hidden", !message);
  }

  function setLoading(button, loading, label) {
    if (loading) {
      button.dataset.label = button.textContent;
      button.classList.add("loading");
      button.disabled = true;
    } else {
      button.classList.remove("loading");
      button.disabled = false;
      if (label) button.textContent = label;
      else if (button.dataset.label) button.textContent = button.dataset.label;
    }
  }

  function copyText(text) {
    if (navigator.clipboard && window.isSecureContext) {
      return navigator.clipboard.writeText(text);
    }
    return new Promise(function (resolve, reject) {
      var area = document.createElement("textarea");
      area.value = text;
      area.style.position = "fixed";
      area.style.opacity = "0";
      document.body.appendChild(area);
      area.select();
      try {
        document.execCommand("copy") ? resolve() : reject(new Error("copy failed"));
      } catch (err) {
        reject(err);
      } finally {
        document.body.removeChild(area);
      }
    });
  }

  function copyWithToast(text, label) {
    copyText(text)
      .then(function () {
        toast(label + " کپی شد");
      })
      .catch(function () {
        toast("کپی ناموفق بود", true);
      });
  }

  // --- api ----------------------------------------------------------------

  function api(path, options) {
    options = options || {};
    var headers = { Accept: "application/json" };
    if (state.token) headers.Authorization = "Bearer " + state.token;
    if (options.body !== undefined) headers["Content-Type"] = "application/json";

    return fetch(API + path, {
      method: options.method || "GET",
      headers: headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      cache: "no-store",
    }).then(function (res) {
      if (res.status === 401 || res.status === 403) {
        signOut(true);
        var unauthorized = new Error("نشست شما منقضی شده است؛ دوباره وارد شوید.");
        unauthorized.status = res.status;
        throw unauthorized;
      }
      return res.text().then(function (text) {
        var data = null;
        if (text) {
          try {
            data = JSON.parse(text);
          } catch (err) {
            data = { message: text };
          }
        }
        if (!res.ok) {
          var error = new Error((data && data.message) || "خطای سرور");
          error.status = res.status;
          error.code = data && data.error;
          throw error;
        }
        return data;
      });
    });
  }

  // --- auth ---------------------------------------------------------------

  function signIn(event) {
    event.preventDefault();
    var button = $("login-submit");
    var identity = $("login-identity").value.trim();
    var password = $("login-password").value;
    showError("login-error", "");
    setLoading(button, true);

    fetch("/api/collections/_superusers/auth-with-password", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ identity: identity, password: password }),
    })
      .then(function (res) {
        return res.json().then(function (data) {
          if (!res.ok || !data.token) throw new Error(data.message || "ورود ناموفق بود.");
          state.token = data.token;
          sessionStorage.setItem(TOKEN_KEY, data.token);
          $("login-password").value = "";
          $("login-view").classList.add("hidden");
          $("panel-view").classList.remove("hidden");
          boot();
        });
      })
      .catch(function (err) {
        showError("login-error", err.message === "Failed to fetch" ? "اتصال به سرور برقرار نشد." : err.message);
      })
      .then(function () {
        setLoading(button, false);
      });
  }

  function signOut(expired) {
    state.token = "";
    sessionStorage.removeItem(TOKEN_KEY);
    $("panel-view").classList.add("hidden");
    $("login-view").classList.remove("hidden");
    if (expired) showError("login-error", "نشست منقضی شد؛ دوباره وارد شوید.");
  }

  // --- meta ---------------------------------------------------------------

  function renderMeta() {
    var meta = state.meta || {};
    var groups = meta.groups || [];

    ["f-group", "b-group"].forEach(function (id) {
      var select = $(id);
      select.innerHTML = "";
      if (groups.length === 0) {
        var none = document.createElement("option");
        none.value = "";
        none.textContent = "پیش‌فرض پنل";
        select.appendChild(none);
        return;
      }
      groups.forEach(function (group) {
        var option = document.createElement("option");
        option.value = group.id;
        option.textContent = group.name || String(group.id);
        if (String(group.id) === String(meta.defaults && meta.defaults.group_id)) option.selected = true;
        select.appendChild(option);
      });
    });

    var pill = $("panel-status");
    var text = pill.querySelector(".pill-text");
    if (meta.panel_ok) {
      pill.className = "pill good";
      text.textContent = "پنل متصل" + (groups.length ? " · " + fa(groups.length) + " گروه" : "");
    } else {
      pill.className = "pill bad";
      text.textContent = "پنل در دسترس نیست";
    }

    var banner = $("config-banner");
    var messages = [];
    if (meta.configured && !meta.configured.admin_credentials && !meta.configured.admin_token) {
      messages.push("دسترسی ادمین پنل تنظیم نشده است: PG_ADMIN_USER و PG_ADMIN_PASS را تنظیم و سرویس را ری‌استارت کنید.");
    }
    if (meta.configured && !meta.configured.sub_template) {
      messages.push("اگر دامنهٔ سرو ساب با دامنهٔ پنل یکی نیست، PG_SUB_URL_TEMPLATE را تنظیم کنید.");
    }
    if (meta.panel_error) messages.push("پنل: " + meta.panel_error);
    banner.textContent = messages.join(" ");
    banner.classList.toggle("hidden", messages.length === 0);
  }

  // --- settings -----------------------------------------------------------

  function renderSettings() {
    var list = $("set-checks");
    if (!list) return;

    var meta = state.meta || {};
    var runtime = meta.runtime || {};
    var groups = meta.groups || [];
    var configured = meta.configured || {};
    var panel = (state.stats && state.stats.panel) || {};

    var pill = $("set-panel-pill");
    var pillText = pill.querySelector(".pill-text");
    if (meta.panel_ok) {
      pill.className = "pill good";
      pillText.textContent = "متصل";
    } else if (meta.panel_error) {
      pill.className = "pill bad";
      pillText.textContent = "خطا";
    } else {
      pill.className = "pill neutral";
      pillText.textContent = "نامشخص";
    }

    $("set-version").textContent = panel.version || "—";
    $("set-groups").textContent = groups.length
      ? fa(numberFormat.format(groups.length)) + " گروه"
      : "بدون گروه";

    var defaultId = meta.defaults && meta.defaults.group_id;
    var defaultGroup = null;
    groups.forEach(function (group) {
      if (String(group.id) === String(defaultId)) defaultGroup = group;
    });
    $("set-default-group").textContent = defaultGroup
      ? defaultGroup.name || String(defaultGroup.id)
      : "پیش‌فرض پنل";

    var subPath = (meta.defaults && meta.defaults.sub_path) || "sub";
    $("set-subpath").textContent = "/" + subPath + "/";
    $("set-timeout").textContent =
      typeof runtime.timeout_ms === "number" ? fa(runtime.timeout_ms) + " میلی‌ثانیه" : "—";
    $("set-cache").textContent =
      typeof runtime.cache_ttl === "number" ? fa(runtime.cache_ttl) + " ثانیه" : "—";
    $("set-fallbacks").textContent = runtime.fallback_count
      ? fa(runtime.fallback_count) + " آدرس"
      : "ندارد";

    var support = $("set-support");
    if (runtime.support_url) {
      support.textContent = runtime.support_url;
      support.href = runtime.support_url;
    } else {
      support.textContent = "—";
      support.removeAttribute("href");
    }

    var checks = [
      {
        label: "PG_ADMIN_USER / PG_ADMIN_PASS",
        ok: !!configured.admin_credentials,
        hint: "برای ساخت کاربر پاسارگارد",
      },
      {
        label: "PG_ADMIN_TOKEN",
        ok: !!configured.admin_token,
        hint: "جایگزین یا مکمل ورود با یوزر و پس",
      },
      {
        label: "PG_SUB_URL_TEMPLATE",
        ok: !!configured.sub_template,
        hint: "وقتی دامنهٔ سرویس ساب جداست",
      },
      {
        label: "اتصال زنده به پنل",
        ok: !!meta.panel_ok,
        hint: meta.panel_error || (panel.version ? "نسخهٔ " + panel.version : "برقرار"),
        okText: "برقرار",
        badText: "قطع",
      },
    ];

    list.innerHTML = "";
    checks.forEach(function (check) {
      var item = document.createElement("li");

      var dot = document.createElement("span");
      dot.className = "check-dot " + (check.ok ? "ok" : "bad");
      item.appendChild(dot);

      var body = document.createElement("div");
      var name = document.createElement("strong");
      name.textContent = check.label;
      var hint = document.createElement("span");
      hint.className = "muted tiny";
      hint.textContent = check.hint;
      body.appendChild(name);
      body.appendChild(hint);
      item.appendChild(body);

      var status = document.createElement("span");
      status.className = "pill " + (check.ok ? "good" : "bad");
      var statusText = document.createElement("span");
      statusText.className = "pill-text";
      statusText.textContent = check.ok
        ? check.okText || "تنظیم شده"
        : check.badText || "تنظیم نشده";
      status.appendChild(statusText);
      item.appendChild(status);

      list.appendChild(item);
    });

    var app = runtime.app || {};
    var code = Number(app.version_code || 0);
    var appPill = $("set-app-state");
    var appText = appPill.querySelector(".pill-text");
    if (code > 0) {
      appPill.className = "pill good";
      appText.textContent = "فعال";
    } else {
      appPill.className = "pill neutral";
      appText.textContent = "غیرفعال";
    }
    $("set-app-code").textContent = code > 0 ? fa(code) : "۰";
    $("set-app-name").textContent = app.version_name || "—";
    $("set-app-url").textContent = app.apk_url || "تنظیم نشده";
    $("set-app-notes").textContent = app.notes || "—";
    $("set-app-copy").classList.toggle("hidden", !app.apk_url);

    $("set-checked").textContent = state.metaAt
      ? "آخرین بررسی: ساعت " + fa(timeFormat.format(new Date(state.metaAt)))
      : "—";
  }

  function reloadMeta() {
    return api("/meta")
      .then(function (meta) {
        state.meta = meta;
        state.metaAt = Date.now();
        renderMeta();
      })
      .catch(function (err) {
        if (err.status !== 401) toast(err.message, true);
      });
  }

  // --- stats --------------------------------------------------------------

  function renderStats() {
    var stats = state.stats || {};
    var totals = stats.totals || {};

    $("s-users").textContent = fa(numberFormat.format(totals.users || 0));
    $("s-users-foot").textContent =
      (totals.paused || 0) > 0 ? fa(totals.paused) + " غیرفعال" : "همه فعال";

    $("s-active").textContent = fa(numberFormat.format(totals.active || 0));
    $("s-active-foot").textContent =
      (totals.users || 0) > 0
        ? fa(Math.round(((totals.active || 0) / totals.users) * 100)) + "٪ از کل"
        : "—";

    $("s-expiring").textContent = fa(numberFormat.format(totals.expiring_7d || 0));
    $("s-expiring-foot").textContent =
      (totals.expired || 0) > 0 ? fa(totals.expired) + " منقضی‌شده" : "بدون منقضی";

    $("s-quota").textContent = formatBytes(totals.quota_bytes || 0);
    $("s-quota-foot").textContent =
      (totals.unlimited || 0) > 0 ? fa(totals.unlimited) + " نامحدود" : "جمع حجم کاربران";

    $("s-new").textContent = fa(numberFormat.format(totals.created_7d || 0));
    $("s-new-foot").textContent = fa(numberFormat.format(totals.created_30d || 0)) + " در ۳۰ روز";

    // --- secondary breakdown --------------------------------------------
    var userCount = Number(totals.users || 0);
    function share(part) {
      return userCount > 0 ? Math.round((Number(part || 0) / userCount) * 100) : 0;
    }

    $("s-paused").textContent = fa(numberFormat.format(totals.paused || 0));
    $("s-paused-foot").textContent = fa(share(totals.paused)) + "٪ از کل";

    $("s-expired").textContent = fa(numberFormat.format(totals.expired || 0));
    $("s-expired-foot").textContent = fa(share(totals.expired)) + "٪ از کل";

    $("s-nosub").textContent = fa(numberFormat.format(totals.without_subscription || 0));
    $("s-nosub-foot").textContent = fa(share(totals.without_subscription)) + "٪ از کل";

    $("s-unlimited").textContent = fa(numberFormat.format(totals.unlimited || 0));
    $("s-unlimited-foot").textContent = fa(share(totals.unlimited)) + "٪ از کل";

    var activeShare = share(totals.active);
    $("m-active").textContent = fa(activeShare) + "٪";
    $("m-active-fill").style.width = Math.min(100, activeShare) + "%";

    var limitedShare = share(userCount - Number(totals.unlimited || 0));
    $("m-quota").textContent = fa(limitedShare) + "٪ · " + formatBytes(totals.quota_bytes || 0);
    $("m-quota-fill").style.width = Math.min(100, limitedShare) + "%";

    var series = stats.series || [];
    var max = 1;
    series.forEach(function (point) {
      if (point.count > max) max = point.count;
    });

    var chart = $("chart");
    chart.innerHTML = "";
    series.forEach(function (point) {
      var col = document.createElement("div");
      col.className = "bar-col";
      var pointDate = new Date(point.date + "T00:00:00Z");
      col.title =
        (isNaN(pointDate.getTime()) ? fa(point.date) : fullDateFormat.format(pointDate)) +
        " · " +
        fa(point.count) +
        " کاربر";

      var bar = document.createElement("div");
      bar.className = "bar";
      var ratio = point.count / max;
      bar.style.height = ratio === 0 ? "4px" : Math.max(8, Math.round(ratio * 100)) + "%";
      if (point.count === 0) bar.style.opacity = "0.35";

      var value = document.createElement("span");
      value.className = "bar-value";
      value.textContent = fa(point.count);
      bar.appendChild(value);

      var label = document.createElement("span");
      label.className = "bar-label";
      var date = new Date(point.date + "T00:00:00Z");
      // Day only: fourteen "13 Azar" labels do not fit on a phone.
      label.textContent = isNaN(date.getTime()) ? "" : fa(date.getUTCDate());

      col.appendChild(bar);
      col.appendChild(label);
      chart.appendChild(col);
    });

    var note = [];
    var panel = stats.panel || {};
    if (panel.ok) note.push("پنل متصل" + (panel.version ? " · نسخهٔ " + panel.version : ""));
    else if (panel.error) note.push("پنل در دسترس نیست: " + panel.error);
    if (state.statsAt) note.push("به‌روزرسانی ساعت " + fa(timeFormat.format(new Date(state.statsAt))));
    $("stats-footnote").textContent = note.join(" · ") || "—";
  }

  function loadStats() {
    return api("/stats")
      .then(function (data) {
        state.stats = data;
        state.statsAt = Date.now();
        renderStats();
        renderSettings();
      })
      .catch(function (err) {
        if (err.status !== 401) console.error("stats failed", err);
      });
  }

  // --- users --------------------------------------------------------------

  function statusOf(user) {
    var live = user.live || {};
    if (live.error === "no_subscription") return { text: "بدون لینک ساب", cls: "bad" };
    if (live.error) return { text: "نامشخص", cls: "warn" };
    if (!user.is_active) return { text: "غیرفعال", cls: "neutral" };
    if (live.can_connect === false) {
      return { text: live.status === "expired" ? "منقضی" : "محدود", cls: "bad" };
    }
    return { text: "فعال", cls: "good" };
  }

  function cell(label, child) {
    var td = document.createElement("td");
    td.dataset.label = label;
    if (typeof child === "string") td.textContent = child;
    else td.appendChild(child);
    return td;
  }

  function usageCell(user) {
    var live = user.live || {};
    if (live.error) {
      return cell("مصرف", live.error === "no_subscription" ? "—" : "در دسترس نیست");
    }
    var used = Number(live.used_traffic || 0);
    var limit = Number(live.data_limit || 0);
    var wrap = document.createElement("div");
    wrap.className = "usage";

    var text = document.createElement("div");
    text.className = "usage-text";
    text.dir = "ltr";
    var usedEl = document.createElement("span");
    usedEl.textContent = formatBytes(used) + " / " + (limit > 0 ? formatBytes(limit) : "∞");
    text.appendChild(usedEl);

    var track = document.createElement("div");
    track.className = "track";
    var fill = document.createElement("div");
    fill.className = "fill";
    var percent = limit > 0 ? Math.min(100, (used / limit) * 100) : 0;
    fill.style.width = percent + "%";
    if (percent >= 85) fill.classList.add("warn");
    track.appendChild(fill);

    wrap.appendChild(text);
    wrap.appendChild(track);
    return cell("مصرف", wrap);
  }

  function renderUsers() {
    var body = $("users-body");
    var filter = state.filter.trim().toLowerCase();
    var rows = state.users.filter(function (user) {
      return !filter || String(user.username || "").toLowerCase().indexOf(filter) !== -1;
    });

    body.innerHTML = "";
    rows.forEach(function (user) {
      var tr = document.createElement("tr");

      var userWrap = document.createElement("div");
      userWrap.className = "cell-user";
      var name = document.createElement("strong");
      name.textContent = user.username;
      userWrap.appendChild(name);
      if (user.provision_source === "admin_panel_bulk") {
        var meta = document.createElement("span");
        meta.className = "muted tiny";
        meta.textContent = "گروهی";
        userWrap.appendChild(meta);
      }
      tr.appendChild(cell("کاربر", userWrap));

      var plan = document.createElement("span");
      plan.dir = "ltr";
      plan.className = "nowrap-ltr";
      plan.textContent = user.plan_note || "—";
      tr.appendChild(cell("پلن", plan));
      tr.appendChild(usageCell(user));

      var expire = document.createElement("div");
      expire.className = "expiry";
      expire.textContent = formatDate(user.expire_at);
      var left = typeof user.live?.days_left === "number" ? user.live.days_left : daysLeft(user.expire_at);
      if (left !== null && user.expire_at) {
        var days = document.createElement("span");
        days.className = "days";
        days.textContent = left >= 0 ? fa(left) + " روز مانده" : fa(Math.abs(left)) + " روز گذشته";
        expire.appendChild(days);
      }
      tr.appendChild(cell("انقضا", expire));

      var status = statusOf(user);
      var pill = document.createElement("span");
      pill.className = "pill " + status.cls;
      var dot = document.createElement("i");
      dot.className = "dot";
      pill.appendChild(dot);
      var pillText = document.createElement("span");
      pillText.className = "pill-text";
      pillText.textContent = status.text;
      pill.appendChild(pillText);
      tr.appendChild(cell("وضعیت", pill));

      var actions = document.createElement("div");
      actions.className = "row-actions";
      actions.style.marginTop = "0";
      if (user.subscription_url) {
        var copyBtn = document.createElement("button");
        copyBtn.type = "button";
        copyBtn.className = "btn mini";
        copyBtn.dataset.action = "copy";
        copyBtn.dataset.url = user.subscription_url;
        copyBtn.textContent = "کپی لینک";
        actions.appendChild(copyBtn);
      }
      var deleteBtn = document.createElement("button");
      deleteBtn.type = "button";
      deleteBtn.className = "btn mini";
      deleteBtn.dataset.action = "delete";
      deleteBtn.dataset.id = user.id;
      deleteBtn.dataset.username = user.username;
      deleteBtn.textContent = "حذف";
      actions.appendChild(deleteBtn);
      tr.appendChild(cell("", actions));

      body.appendChild(tr);
    });

    $("users-empty").classList.toggle("hidden", rows.length > 0);
    $("users-empty").textContent = filter
      ? "کاربری با این نام پیدا نشد."
      : "کاربری ثبت نشده است.";
    $("users-count").textContent =
      fa(state.users.length) + " کاربر" + (state.total > state.users.length ? " از " + fa(state.total) : "") + " · با وضعیت زنده";
  }

  function loadUsers() {
    return api("/users?perPage=100&live=1")
      .then(function (data) {
        state.users = data.items || [];
        state.total = data.totalItems || state.users.length;
        state.usersLoaded = true;
        renderUsers();
      })
      .catch(function (err) {
        state.usersLoaded = false;
        if (err.status !== 401) toast(err.message, true);
      });
  }

  // --- create -------------------------------------------------------------

  function readPlan(presetId, gbId, dateWrapId, dateId) {
    var preset = $(presetId).value;
    var plan = { data_limit_gb: Number($(gbId).value || 0) };
    if (preset === "custom") {
      plan.expire_date = $(dateId).value;
    } else if (preset !== "never") {
      plan.expire_days = Number(preset);
    }
    return plan;
  }

  function groupValue(id) {
    var value = $(id).value;
    return value ? [value] : undefined;
  }

  function toggleDateWrap(presetId, wrapId) {
    $(wrapId).classList.toggle("hidden", $(presetId).value !== "custom");
  }

  function renderResult(payload) {
    var user = payload.user || {};
    $("result-caption").textContent = "آخرین کاربر ساخته‌شده · " + formatDate(new Date().toISOString());
    $("r-username").textContent = payload.credentials.username;
    $("r-password").textContent = payload.credentials.password;
    $("r-plan").textContent = user.plan_note || "—";
    $("r-sub").textContent = (payload.panel && payload.panel.subscription_url) || "—";
    $("result-body").classList.remove("hidden");
    $("result-empty").classList.add("hidden");
    var badge = $("result-badge");
    badge.classList.remove("hidden");
    badge.textContent =
      payload.generated && payload.generated.username ? "رندوم" : "دستی";
  }

  function submitCreate(event) {
    event.preventDefault();
    var button = $("create-submit");
    showError("create-error", "");

    var body = readPlan("f-days-preset", "f-gb", "f-expire-date-wrap", "f-expire-date");
    var username = $("f-username").value.trim();
    var password = $("f-password").value;
    if (username) body.username = username;
    if (password) body.password = password;
    if (!$("f-username").value.trim()) body.username_length = Number($("f-length").value || 6);
    body.group_ids = groupValue("f-group");
    body.note = $("f-note").value.trim();

    if (body.expire_date === "") {
      showError("create-error", "تاریخ انقضا را انتخاب کنید.");
      return;
    }

    setLoading(button, true);
    api("/users", { method: "POST", body: body })
      .then(function (data) {
        renderResult(data);
        $("f-username").value = "";
        $("f-password").value = "";
        $("f-note").value = "";
        toast("کاربر " + data.credentials.username + " ساخته شد");
        return Promise.all([loadUsers(), loadStats()]);
      })
      .catch(function (err) {
        showError("create-error", err.message);
      })
      .then(function () {
        setLoading(button, false, "ساخت کاربر");
      });
  }

  function submitBulk(event) {
    event.preventDefault();
    var button = $("bulk-submit");
    showError("bulk-error", "");

    var body = readPlan("b-days-preset", "b-gb", "b-expire-date-wrap", "b-expire-date");
    body.count = Number($("b-count").value || 0);
    body.username_length = Number($("b-length").value || 6);
    body.group_ids = groupValue("b-group");
    body.note = $("b-note").value.trim();

    if (body.count < 1 || body.count > 50) {
      showError("bulk-error", "تعداد باید بین ۱ تا ۵۰ باشد.");
      return;
    }
    if (body.expire_date === "") {
      showError("bulk-error", "تاریخ انقضا را انتخاب کنید.");
      return;
    }

    setLoading(button, true, "ساخت گروهی");
    var label = button.textContent;
    button.textContent = "در حال ساخت…";

    api("/users/bulk", { method: "POST", body: body })
      .then(function (data) {
        state.bulkRows = data.created || [];
        renderBulk(data);
        toast(fa(state.bulkRows.length) + " کاربر از " + fa(data.requested) + " ساخته شد");
        return Promise.all([loadUsers(), loadStats()]);
      })
      .catch(function (err) {
        showError("bulk-error", err.message);
      })
      .then(function () {
        setLoading(button, false, label);
      });
  }

  function renderBulk(data) {
    var card = $("bulk-result-card");
    card.classList.remove("hidden");

    var body = $("bulk-body");
    body.innerHTML = "";
    (data.created || []).forEach(function (item, index) {
      var tr = document.createElement("tr");
      tr.appendChild(cell("#", fa(index + 1)));

      var name = document.createElement("code");
      name.textContent = item.credentials.username;
      tr.appendChild(cell("نام کاربری", name));

      var pass = document.createElement("code");
      pass.textContent = item.credentials.password;
      tr.appendChild(cell("رمز عبور", pass));

      var bulkPlan = document.createElement("span");
      bulkPlan.dir = "ltr";
      bulkPlan.textContent = item.user.plan_note || "—";
      tr.appendChild(cell("پلن", bulkPlan));

      var link = document.createElement("div");
      link.className = "row-actions";
      link.style.marginTop = "0";
      var copy = document.createElement("button");
      copy.type = "button";
      copy.className = "btn mini";
      copy.dataset.action = "copy";
      copy.dataset.url = item.panel.subscription_url;
      copy.textContent = "کپی لینک";
      link.appendChild(copy);
      tr.appendChild(cell("لینک ساب", link));

      body.appendChild(tr);
    });

    var summary = fa((data.created || []).length) + " از " + fa(data.requested) + " کاربر ساخته شد";
    if (data.errors && data.errors.length) summary += " · " + fa(data.errors.length) + " خطا";
    $("bulk-summary").textContent = summary;

    var errors = $("bulk-errors");
    errors.innerHTML = "";
    if (data.errors && data.errors.length) {
      data.errors.forEach(function (item) {
        var row = document.createElement("div");
        row.textContent = "ردیف " + fa(item.index) + ": " + item.message;
        errors.appendChild(row);
      });
      errors.classList.remove("hidden");
    } else {
      errors.classList.add("hidden");
    }
  }

  function bulkPlainText() {
    return state.bulkRows
      .map(function (item) {
        return [item.credentials.username, item.credentials.password, item.panel.subscription_url].join("\t");
      })
      .join("\n");
  }

  function downloadBulkCsv() {
    if (!state.bulkRows.length) return;
    var lines = ["username,password,plan,subscription_url"];
    state.bulkRows.forEach(function (item) {
      var plan = (item.user.plan_note || "").replace(/,/g, " ");
      lines.push(
        [item.credentials.username, item.credentials.password, plan, item.panel.subscription_url]
          .map(function (value) {
            return '"' + String(value).replace(/"/g, '""') + '"';
          })
          .join(",")
      );
    });

    var stamp = new Date().toISOString().slice(0, 16).replace(/[:T]/g, "-");
    var blob = new Blob(["\uFEFF" + lines.join("\r\n")], { type: "text/csv;charset=utf-8" });
    var url = URL.createObjectURL(blob);
    var link = document.createElement("a");
    link.href = url;
    link.download = "magsin-users-" + stamp + ".csv";
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  }

  // --- delete -------------------------------------------------------------

  var pendingDelete = null;

  function askDelete(username, id) {
    pendingDelete = { username: username, id: id };
    $("modal-text").textContent =
      "کاربر " + username + " از برنامه و از پنل پاسارگارد حذف می‌شود. این کار قابل بازگشت نیست.";
    $("modal").classList.remove("hidden");
    $("modal-confirm").focus();
  }

  function closeModal() {
    pendingDelete = null;
    $("modal").classList.add("hidden");
  }

  function confirmDelete() {
    if (!pendingDelete) return;
    var target = pendingDelete;
    var button = $("modal-confirm");
    setLoading(button, true, "حذف");

    api("/users/" + encodeURIComponent(target.id), { method: "DELETE" })
      .then(function () {
        closeModal();
        toast("کاربر " + target.username + " حذف شد");
        return Promise.all([loadUsers(), loadStats()]);
      })
      .catch(function (err) {
        toast(err.message, true);
      })
      .then(function () {
        setLoading(button, false, "حذف");
      });
  }

  // --- boot ---------------------------------------------------------------

  function boot() {
    $("panel-view").classList.remove("hidden");
    $("login-view").classList.add("hidden");

    return api("/meta")
      .then(function (meta) {
        state.meta = meta;
        state.metaAt = Date.now();
        renderMeta();
      })
      .catch(function (err) {
        if (err.status !== 401) toast(err.message, true);
      })
      .then(function () {
        return loadStats();
      })
      .then(function () {
        showPane(state.pane);
      });
  }

  /** Tab switching: one section visible at a time, restored per browser tab. */
  function showPane(name) {
    if (PANES.indexOf(name) === -1) name = "stats";
    state.pane = name;
    sessionStorage.setItem(PANE_KEY, name);

    PANES.forEach(function (key) {
      var pane = $("pane-" + key);
      if (pane) pane.classList.toggle("hidden", key !== name);
    });

    var tabs = document.querySelectorAll(".nav-tabs .tab");
    for (var i = 0; i < tabs.length; i++) {
      var active = tabs[i].dataset.pane === name;
      tabs[i].classList.toggle("active", active);
      tabs[i].setAttribute("aria-selected", String(active));
    }

    // The user list is expensive (live panel lookups), so it loads on demand.
    if (name === "users") ensureUsers();
    if (name === "settings") renderSettings();
  }

  function ensureUsers() {
    if (state.usersLoaded) return Promise.resolve();
    return loadUsers();
  }

  function toggleTab(which) {
    var single = which === "single";
    $("tab-single").classList.toggle("active", single);
    $("tab-bulk").classList.toggle("active", !single);
    $("tab-single").setAttribute("aria-selected", String(single));
    $("tab-bulk").setAttribute("aria-selected", String(!single));
    $("pane-single").classList.toggle("hidden", !single);
    $("pane-bulk").classList.toggle("hidden", single);
  }

  function pingPanel(trigger) {
    var button = trigger || $("btn-ping");
    if (button.disabled) return;
    setLoading(button, true, button.textContent);
    api("/ping", { method: "POST" })
      .then(function (data) {
        toast(
          "اتصال برقرار است" +
            (data.system && data.system.version ? " · نسخه پنل " + data.system.version : "") +
            (data.groups && data.groups.length ? " · " + fa(data.groups.length) + " گروه" : "")
        );
        return api("/meta").then(function (meta) {
          state.meta = meta;
          renderMeta();
        });
      })
      .catch(function (err) {
        toast("اتصال به پنل ناموفق: " + err.message, true);
      })
      .then(function () {
        setLoading(button, false, "تست اتصال");
      });
  }

  // --- wiring -------------------------------------------------------------

  document.addEventListener("DOMContentLoaded", function () {
    $("login-form").addEventListener("submit", signIn);
    $("btn-logout").addEventListener("click", function () {
      signOut(false);
      toast("خارج شدید");
    });

    $("create-form").addEventListener("submit", submitCreate);
    $("bulk-form").addEventListener("submit", submitBulk);

    $("tab-single").addEventListener("click", function () {
      toggleTab("single");
    });
    $("tab-bulk").addEventListener("click", function () {
      toggleTab("bulk");
    });

    $("f-days-preset").addEventListener("change", function () {
      toggleDateWrap("f-days-preset", "f-expire-date-wrap");
    });
    $("b-days-preset").addEventListener("change", function () {
      toggleDateWrap("b-days-preset", "b-expire-date-wrap");
    });

    $("btn-random-username").addEventListener("click", function () {
      var length = Number($("f-length").value || 6);
      $("f-username").value = randomString(USERNAME_ALPHABET, length);
    });
    $("btn-random-password").addEventListener("click", function () {
      $("f-password").value = randomString(PASSWORD_ALPHABET, 14);
    });

    $("f-username").addEventListener("input", function () {
      this.value = this.value.replace(/[^a-zA-Z0-9]/g, "").toLowerCase();
    });

    document.querySelectorAll("[data-copy]").forEach(function (button) {
      button.addEventListener("click", function () {
        copyWithToast($(button.dataset.copy).textContent, "مقدار");
      });
    });

    $("users-body").addEventListener("click", function (event) {
      var button = event.target.closest("button[data-action]");
      if (!button) return;
      if (button.dataset.action === "copy") {
        copyWithToast(button.dataset.url, "لینک ساب");
      } else if (button.dataset.action === "delete") {
        askDelete(button.dataset.username, button.dataset.id);
      }
    });

    $("bulk-body").addEventListener("click", function (event) {
      var button = event.target.closest("button[data-action='copy']");
      if (button) copyWithToast(button.dataset.url, "لینک ساب");
    });

    $("btn-bulk-copy").addEventListener("click", function () {
      if (!state.bulkRows.length) return;
      copyWithToast(bulkPlainText(), "فهرست");
    });
    $("btn-bulk-csv").addEventListener("click", downloadBulkCsv);

    // section tabs
    document.querySelectorAll(".nav-tabs .tab").forEach(function (tab) {
      tab.addEventListener("click", function () {
        showPane(tab.dataset.pane);
      });
    });

    $("btn-refresh").addEventListener("click", function () {
      var button = $("btn-refresh");
      setLoading(button, true, "به‌روزرسانی");
      Promise.all([loadUsers(), loadStats()]).then(function () {
        setLoading(button, false, "به‌روزرسانی");
        toast("به‌روزرسانی شد");
      });
    });

    $("btn-stats-refresh").addEventListener("click", function () {
      var button = $("btn-stats-refresh");
      setLoading(button, true, "به‌روزرسانی");
      loadStats().then(function () {
        setLoading(button, false, "به‌روزرسانی");
      });
    });

    $("set-reload").addEventListener("click", function () {
      var button = $("set-reload");
      setLoading(button, true, "به‌روزرسانی");
      Promise.all([reloadMeta(), loadStats()]).then(function () {
        setLoading(button, false, "به‌روزرسانی");
        toast("تنظیمات به‌روزرسانی شد");
      });
    });

    $("set-ping").addEventListener("click", function () {
      pingPanel($("set-ping"));
    });

    $("set-logout").addEventListener("click", function () {
      signOut(false);
      toast("خارج شدید");
    });

    $("set-app-copy").addEventListener("click", function () {
      var app = (state.meta && state.meta.runtime && state.meta.runtime.app) || {};
      if (app.apk_url) copyWithToast(app.apk_url, "لینک APK");
    });

    $("btn-ping").addEventListener("click", function () {
      pingPanel();
    });

    $("users-search").addEventListener("input", function () {
      state.filter = this.value;
      renderUsers();
    });

    $("modal-cancel").addEventListener("click", closeModal);
    $("modal-confirm").addEventListener("click", confirmDelete);
    $("modal").addEventListener("click", function (event) {
      if (event.target === $("modal")) closeModal();
    });
    document.addEventListener("keydown", function (event) {
      if (event.key === "Escape" && !$("modal").classList.contains("hidden")) closeModal();
    });

    if (state.token) boot();
  });
})();
