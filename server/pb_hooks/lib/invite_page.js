/// <reference path="../../pb_data/types.d.ts" />

/**
 * Public invite landing page, served at GET /i/{code}.
 *
 * A referral link has to work for someone who does not have the app yet, so
 * this page tries the `magsin://invite?code=...` deep link first (the app opens
 * with the code already filled in) and falls back to the APK download when the
 * app is not installed. Nothing here is secret: only the public landing, the
 * code and the download URL.
 */

var $config = require(__hooks + "/lib/config.js");

function escapeHtml(value) {
    return String(value)
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
}

function escapeJs(value) {
    return String(value)
        .replace(/\\/g, "\\\\")
        .replace(/"/g, '\\"')
        .replace(/</g, "\\u003c")
        .replace(/\r|\n/g, "");
}

function normaliseCode(raw) {
    return String(raw || "")
        .toUpperCase()
        .replace(/[^A-Z0-9]/g, "")
        .slice(0, 16);
}

function page(e) {
    var code = normaliseCode(e.request.pathValue("code"));
    if (code.length < 4) {
        return e.html(404, "<!doctype html><meta charset=\"utf-8\"><title>Magsin</title>" +
            "<p style=\"font-family:sans-serif;padding:32px\">کد دعوت معتبر نیست.</p>");
    }

    var deepLink = $config
        .inviteDeepLinkTemplate()
        .replace("{code}", encodeURIComponent(code));
    var apk = $config.appApkUrl();
    var bonus = $config.referralBonusGb();

    e.response.header().set("Cache-Control", "no-store, max-age=0");
    e.response.header().set("Content-Type", "text/html; charset=utf-8");

    var download = apk
        ? '<a class="btn ghost" href="' + escapeHtml(apk) + '">دانلود برنامه</a>'
        : "";

    return e.html(
        200,
        '<!doctype html>\n' +
        '<html lang="fa" dir="rtl">\n' +
        '<head>\n' +
        '<meta charset="utf-8">\n' +
        '<meta name="viewport" content="width=device-width, initial-scale=1">\n' +
        '<title>دعوت به مگسین</title>\n' +
        '<style>\n' +
        ':root{color-scheme:dark}\n' +
        '*{box-sizing:border-box}\n' +
        'body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;' +
        'padding:24px;font-family:Vazirmatn,system-ui,-apple-system,"Segoe UI",Tahoma,sans-serif;' +
        'background:radial-gradient(120% 90% at 50% 0%,#1b2340 0%,#0c1020 60%,#080b15 100%);color:#eef1ff}\n' +
        '.card{width:100%;max-width:420px;background:rgba(23,29,50,.92);border:1px solid rgba(120,140,220,.22);' +
        'border-radius:26px;padding:28px 24px;text-align:center;box-shadow:0 24px 60px rgba(0,0,0,.45)}\n' +
        '.badge{display:inline-block;font-size:11px;letter-spacing:.28em;color:#8fa2ff;margin-bottom:14px}\n' +
        'h1{font-size:21px;line-height:1.6;margin:0 0 10px}\n' +
        'p{margin:0 0 16px;font-size:14px;line-height:1.9;color:#a8b1cc}\n' +
        'b{color:#c9d3ff}\n' +
        '.code{direction:ltr;font-family:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;' +
        'font-size:32px;letter-spacing:.22em;font-weight:700;color:#fff;background:rgba(255,255,255,.05);' +
        'border:1px dashed rgba(140,160,255,.4);border-radius:18px;padding:16px 10px 16px 22px;margin:18px 0 22px}\n' +
        '.btn{display:block;padding:15px 18px;border-radius:16px;font-size:16px;font-weight:700;' +
        'text-decoration:none;margin-bottom:10px}\n' +
        '.primary{background:linear-gradient(135deg,#5b6dff,#8f5bff);color:#fff}\n' +
        '.ghost{background:rgba(255,255,255,.06);color:#cdd5ff;border:1px solid rgba(140,160,255,.28)}\n' +
        '.note{font-size:12px;color:#7d87a6;margin:14px 0 0}\n' +
        '.hidden{display:none}\n' +
        '</style>\n' +
        '</head>\n' +
        '<body>\n' +
        '<div class="card">\n' +
        '<div class="badge">MAGSIN</div>\n' +
        '<h1>دوستتان شما را به مگسین دعوت کرد</h1>\n' +
        '<p>با وارد کردن این کد، <b>' + bonus + ' گیگابایت</b> به اشتراک هر دوی شما اضافه می‌شود.</p>\n' +
        '<div class="code">' + escapeHtml(code) + '</div>\n' +
        '<a class="btn primary" id="open" href="' + escapeHtml(deepLink) + '">باز کردن برنامه</a>\n' +
        download + '\n' +
        '<p class="note">اگر برنامه باز نشد، نصبش کنید؛ کد در صفحهٔ ورود خودکار پر می‌شود.</p>\n' +
        '</div>\n' +
        '<script>\n' +
        '(function () {\n' +
        '  var deep = "' + escapeJs(deepLink) + '";\n' +
        '  var apk = "' + escapeJs(apk) + '";\n' +
        '  var left = false;\n' +
        '  document.addEventListener("visibilitychange", function () {\n' +
        '    if (document.hidden) left = true;\n' +
        '  });\n' +
        '  window.addEventListener("pagehide", function () { left = true; });\n' +
        '  // One tap on "باز کردن برنامه" is enough; trying it on load saves the tap\n' +
        '  // when a browser opens the link directly.\n' +
        '  setTimeout(function () {\n' +
        '    if (left) return;\n' +
        '    try { window.location.href = deep; } catch (err) { /* unsupported scheme */ }\n' +
        '    if (!apk) return;\n' +
        '    // The deep link did not leave the page: the app is not installed.\n' +
        '    setTimeout(function () {\n' +
        '      if (!left && !document.hidden) window.location.href = apk;\n' +
        '    }, 1600);\n' +
        '  }, 400);\n' +
        '})();\n' +
        '</script>\n' +
        '</body>\n' +
        '</html>'
    );
}

module.exports = { handle: page };
