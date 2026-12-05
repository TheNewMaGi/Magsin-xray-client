/* Magsin admin panel — vanilla JS, no build step. */

(function () {
  "use strict";

  var API = "/api/magsin/admin";
  var TOKEN_KEY = "magsin_admin_token";
  var PANE_KEY = "magsin_admin_pane";
  var LANG_KEY = "magsin_admin_lang";
  var THEME_KEY = "magsin_admin_theme";
  var PANES = ["stats", "users", "settings"];

  var state = {
    token: sessionStorage.getItem(TOKEN_KEY) || "",
    pane: sessionStorage.getItem(PANE_KEY) || "stats",
    lang: localStorage.getItem(LANG_KEY) === "en" ? "en" : "fa",
    theme: localStorage.getItem(THEME_KEY) === "light" ? "light" : "dark",
    meta: null,
    metaAt: null,
    stats: null,
    statsAt: null,
    users: [],
    usersLoaded: false,
    total: 0,
    filter: "",
    bulkRows: [],
    lastBulk: null,
    lastResult: null,
  };

  var $ = function (id) {
    return document.getElementById(id);
  };

  // --- i18n ---------------------------------------------------------------

  var I18N = {
    fa: {
      "brand.sub": "پنل مدیریت",
      "login.sub": "پنل مدیریت کاربران و اشتراک‌ها",
      "login.identity": "ایمیل مدیر",
      "login.password": "رمز عبور",
      "login.submit": "ورود به پنل",
      "login.hint": "این صفحه فقط با حساب سوپر‌یوزر PocketBase باز می‌شود. توصیه می‌شود از طریق تونل SSH استفاده شود.",
      "theme.light": "حالت روشن",
      "theme.dark": "حالت تاریک",
      "nav.section": "بخش‌ها",
      "nav.stats": "آمار",
      "nav.users": "کاربران",
      "nav.settings": "تنظیمات",
      "pane.statsSub": "نمای کلی کاربران و اشتراک‌ها",
      "pane.usersSub": "ساخت، جستجو و مدیریت کاربران",
      "pane.settingsSub": "پیکربندی و وضعیت اتصال",
      "status.checking": "در حال بررسی…",
      "status.connected": "پنل متصل",
      "status.unavailable": "پنل در دسترس نیست",
      "action.ping": "تست اتصال",
      "action.logout": "خروج",
      "action.refresh": "به‌روزرسانی",
      "action.copyLink": "کپی لینک",
      "action.delete": "حذف",
      "action.edit": "ویرایش",
      "action.signOutPanel": "خروج از پنل",
      "stats.total": "کل کاربران",
      "stats.active": "فعال",
      "stats.expiring": "انقضا در ۷ روز",
      "stats.quota": "حجم تخصیص‌یافته",
      "stats.new": "جدید در ۷ روز",
      "stats.breakdown": "تفکیک وضعیت",
      "stats.breakdownSub": "بر اساس همهٔ کاربران ساخته‌شده در این اپ",
      "stats.paused": "متوقف‌شده",
      "stats.expired": "منقضی‌شده",
      "stats.nosub": "بدون لینک ساب",
      "stats.unlimited": "حجم نامحدود",
      "stats.meterActive": "سهم کاربران فعال",
      "stats.meterQuota": "کاربران با حجم محدود",
      "stats.chart": "روند ساخت کاربر",
      "stats.chartSub": "۱۴ روز گذشته",
      "stats.chartLegend": "کاربر جدید",
      "foot.allActive": "همه فعال",
      "foot.inactive": "{n} غیرفعال",
      "foot.ofTotal": "{n}٪ از کل",
      "foot.expiredCount": "{n} منقضی‌شده",
      "foot.noneExpired": "بدون منقضی",
      "foot.unlimitedCount": "{n} نامحدود",
      "foot.totalQuota": "جمع حجم کاربران",
      "foot.in30": "{n} در ۳۰ روز",
      "users.create": "ساخت کاربر",
      "users.createSub": "کاربر پاسارگارد و حساب اپ با هم ساخته می‌شوند",
      "users.tabSingle": "تک کاربر",
      "users.tabBulk": "ساخت گروهی",
      "users.createSubmit": "ساخت کاربر",
      "users.bulkSubmit": "ساخت گروهی",
      "users.list": "کاربران",
      "users.search": "جستجوی نام کاربری…",
      "users.empty": "کاربری ثبت نشده است.",
      "users.filterEmpty": "کاربری با این نام پیدا نشد.",
      "users.count": "{n} کاربر",
      "users.countOf": "{n} کاربر از {total}",
      "users.liveNote": "· با وضعیت زنده",
      "form.username": "نام کاربری",
      "form.usernameHint": "حروف و عدد، ۱ تا ۳۲",
      "form.random": "رندوم",
      "form.password": "رمز عبور",
      "form.passwordHint": "حداقل ۸ کاراکتر",
      "form.quota": "حجم",
      "form.quotaHint": "گیگابایت · ۰ = نامحدود",
      "form.days": "مدت اعتبار",
      "form.expireDate": "تاریخ انقضا",
      "form.group": "گروه پنل",
      "form.length": "طول نام رندوم",
      "form.note": "یادداشت",
      "form.optional": "اختیاری",
      "form.bulkNoteHint": "اختیاری · روی همه اعمال می‌شود",
      "form.bulkHint": "نام و رمز هر کاربر خودکار ساخته می‌شود؛ فهرست نهایی با لینک ساب و خروجی CSV نمایش داده می‌شود.",
      "form.count": "تعداد",
      "form.countHint": "۱ تا ۵۰",
      "form.quotaEach": "حجم هر کاربر",
      "days.30": "۳۰ روز",
      "days.60": "۶۰ روز",
      "days.90": "۹۰ روز",
      "days.180": "۱۸۰ روز",
      "days.365": "۳۶۵ روز",
      "days.custom": "تاریخ دقیق…",
      "days.never": "بدون انقضا",
      "length.4": "۴ کاراکتر",
      "length.6": "۶ کاراکتر",
      "length.8": "۸ کاراکتر",
      "length.10": "۱۰ کاراکتر",
      "result.title": "آخرین کاربر ساخته‌شده",
      "result.none": "هنوز کاربری ساخته نشده است",
      "result.empty": "فرم را پر کنید؛ نتیجه با تمام جزئیات اینجا ظاهر می‌شود.",
      "result.caption": "آخرین کاربر ساخته‌شده · {date}",
      "result.random": "رندوم",
      "result.manual": "دستی",
      "field.user": "کاربر",
      "field.username": "نام کاربری",
      "field.password": "رمز عبور",
      "field.plan": "پلن",
      "field.sub": "لینک ساب",
      "field.usage": "مصرف",
      "field.expiry": "انقضا",
      "field.status": "وضعیت",
      "copy.username": "کپی نام",
      "copy.password": "کپی رمز",
      "copy.link": "کپی لینک",
      "bulk.title": "نتیجه ساخت گروهی",
      "bulk.copyAll": "کپی همه",
      "bulk.csv": "دانلود CSV",
      "bulk.summary": "{n} از {requested} کاربر ساخته شد",
      "bulk.summaryErrors": "{n} خطا",
      "bulk.rowError": "ردیف {n}: {message}",
      "bulk.tag": "گروهی",
      "status.active": "فعال",
      "status.paused": "غیرفعال",
      "status.expired": "منقضی",
      "status.limited": "محدود",
      "status.noSub": "بدون لینک ساب",
      "status.unknown": "نامشخص",
      "status.locked": "قفل‌شده",
      "edit.title": "ویرایش کاربر",
      "edit.keepExpiry": "بدون تغییر",
      "edit.keepGroup": "بدون تغییر",
      "edit.noteHint": "اختیاری · خالی = بدون تغییر",
      "edit.passwordHint": "خالی = بدون تغییر",
      "edit.lock": "قفل ورود",
      "edit.lockHint": "تا وقتی قفل است، کاربر نمی‌تواند وارد اپ شود.",
      "edit.save": "ذخیره",
      "edit.revoke": "لینک ساب جدید",
      "edit.revokeConfirm": "تأیید بازنشانی؟",
      "edit.revokeHint": "با بازنشانی، لینک ساب قبلی فوراً از کار می‌افتد و یک لینک تازه ساخته می‌شود. کاربر باید از لینک جدید استفاده کند.",
      "edit.revoked": "لینک ساب بازنشانی شد",
      "edit.saved": "تغییرات ذخیره شد",
      "edit.noChanges": "تغییری وجود ندارد",
      "usage.unavailable": "در دسترس نیست",
      "expiry.daysLeft": "{n} روز مانده",
      "expiry.daysAgo": "{n} روز گذشته",
      "settings.panel": "وضعیت پنل",
      "settings.panelSub": "اتصال زنده به پاسارگارد",
      "settings.version": "نسخه پنل",
      "settings.groups": "گروه‌ها",
      "settings.defaultGroup": "گروه پیش‌فرض",
      "settings.subPath": "مسیر لینک ساب",
      "settings.timeout": "تایم‌اوت درخواست",
      "settings.cache": "کش نتایج",
      "settings.fallbacks": "آدرس جایگزین پنل",
      "settings.support": "پشتیبانی",
      "settings.access": "دسترسی‌های ادمین",
      "settings.accessSub": "کلیدهایی که هوک از env می‌خواند",
      "settings.accessHint": "مقادیر این کلیدها هرگز به مرورگر فرستاده نمی‌شوند؛ فقط «تنظیم شده / تنظیم نشده» مشخص است.",
      "settings.app": "کانال آپدیت اپ",
      "settings.appSub": "پاسخ",
      "settings.appName": "نام نسخه",
      "settings.appUrl": "لینک APK",
      "settings.appNotes": "یادداشت",
      "settings.copyApk": "کپی لینک APK",
      "settings.appHint": "اپ فقط وقتی نسخهٔ جدید را پیشنهاد می‌دهد که versionCode از نسخهٔ نصب‌شده بزرگ‌تر باشد. برای خاموش کردن، مقدار ۰ بگذارید.",
      "settings.session": "نشست",
      "settings.sessionSub": "امنیت دسترسی",
      "settings.sessionType": "نوع نشست",
      "settings.sessionValue": "سوپر‌یوزر PocketBase",
      "settings.tokenStore": "محل نگهداری توکن",
      "settings.lifetime": "طول عمر",
      "settings.lifetimeValue": "تا بستن تب",
      "settings.sessionHint": "توکن فقط در همین تب می‌ماند و با بستن آن پاک می‌شود. برای دسترسی از راه دور از تونل SSH استفاده کنید.",
      "settings.connected": "متصل",
      "settings.error": "خطا",
      "settings.unknown": "نامشخص",
      "settings.groupsCount": "{n} گروه",
      "settings.noGroups": "بدون گروه",
      "settings.panelDefault": "پیش‌فرض پنل",
      "settings.millis": "{n} میلی‌ثانیه",
      "settings.seconds": "{n} ثانیه",
      "settings.addresses": "{n} آدرس",
      "settings.none": "ندارد",
      "settings.notSet": "تنظیم نشده",
      "settings.active": "فعال",
      "settings.inactive": "غیرفعال",
      "settings.checkedAt": "آخرین بررسی: ساعت {time}",
      "settings.checkCreds": "برای ساخت کاربر پاسارگارد",
      "settings.checkCredsHint": "جایگزین یا مکمل ورود با یوزر و پس",
      "settings.checkSub": "وقتی دامنهٔ سرویس ساب جداست",
      "settings.checkPanel": "اتصال زنده به پنل",
      "settings.checkPanelOk": "برقرار",
      "settings.checkPanelBad": "قطع",
      "settings.okValue": "تنظیم شده",
      "settings.badValue": "تنظیم نشده",
      "settings.versionNote": "نسخهٔ {v}",
      "settings.connectedNote": "برقرار",
      "foot.note": "Magsin · دسترسی محدود به مدیر سیستم",
      "modal.title": "حذف کاربر",
      "modal.cancel": "انصراف",
      "modal.delete": "حذف",
      "modal.text": "کاربر {name} از برنامه و از پنل پاسارگارد حذف می‌شود. این کار قابل بازگشت نیست.",
      "msg.sessionExpired": "نشست شما منقضی شده است؛ دوباره وارد شوید.",
      "msg.serverError": "خطای سرور",
      "msg.loginFailed": "ورود ناموفق بود.",
      "msg.loginExpired": "نشست منقضی شد؛ دوباره وارد شوید.",
      "msg.networkError": "اتصال به سرور برقرار نشد.",
      "msg.configCreds": "دسترسی ادمین پنل تنظیم نشده است: PG_ADMIN_USER و PG_ADMIN_PASS را تنظیم و سرویس را ری‌استارت کنید.",
      "msg.configSub": "اگر دامنهٔ سرو ساب با دامنهٔ پنل یکی نیست، PG_SUB_URL_TEMPLATE را تنظیم کنید.",
      "msg.panelPrefix": "پنل: {error}",
      "msg.copyDone": "{label} کپی شد",
      "msg.copyFailed": "کپی ناموفق بود",
      "msg.refreshDone": "به‌روزرسانی شد",
      "msg.settingsReloaded": "تنظیمات به‌روزرسانی شد",
      "msg.signedOut": "خارج شدید",
      "msg.created": "کاربر {name} ساخته شد",
      "msg.deleted": "کاربر {name} حذف شد",
      "msg.bulkCreated": "{n} کاربر از {requested} ساخته شد",
      "msg.connectionOk": "اتصال برقرار است",
      "msg.connectionFail": "اتصال به پنل ناموفق: {error}",
      "msg.panelVersion": " · نسخه پنل {v}",
      "msg.groupCount": " · {n} گروه",
      "msg.dateInvalid": "تاریخ انقضا را انتخاب کنید.",
      "msg.countInvalid": "تعداد باید بین ۱ تا ۵۰ باشد.",
      "msg.labelValue": "مقدار",
      "msg.labelSub": "لینک ساب",
      "msg.labelList": "فهرست",
      "msg.labelApk": "لینک APK",
    },
    en: {
      "brand.sub": "Admin panel",
      "login.sub": "User and subscription management",
      "login.identity": "Admin email",
      "login.password": "Password",
      "login.submit": "Sign in",
      "login.hint": "This page only opens with a PocketBase superuser account. Access through an SSH tunnel is recommended.",
      "theme.light": "Light mode",
      "theme.dark": "Dark mode",
      "nav.section": "Sections",
      "nav.stats": "Overview",
      "nav.users": "Users",
      "nav.settings": "Settings",
      "pane.statsSub": "Overview of users and subscriptions",
      "pane.usersSub": "Create, search and manage users",
      "pane.settingsSub": "Configuration and connection status",
      "status.checking": "Checking…",
      "status.connected": "Panel connected",
      "status.unavailable": "Panel unavailable",
      "action.ping": "Test connection",
      "action.logout": "Sign out",
      "action.refresh": "Refresh",
      "action.copyLink": "Copy link",
      "action.delete": "Delete",
      "action.edit": "Edit",
      "action.signOutPanel": "Sign out of panel",
      "stats.total": "Total users",
      "stats.active": "Active",
      "stats.expiring": "Expiring in 7 days",
      "stats.quota": "Allocated quota",
      "stats.new": "New in 7 days",
      "stats.breakdown": "Status breakdown",
      "stats.breakdownSub": "Across every user created by this app",
      "stats.paused": "Paused",
      "stats.expired": "Expired",
      "stats.nosub": "No subscription",
      "stats.unlimited": "Unlimited quota",
      "stats.meterActive": "Active users share",
      "stats.meterQuota": "Users with a quota",
      "stats.chart": "Signups over time",
      "stats.chartSub": "Last 14 days",
      "stats.chartLegend": "New users",
      "foot.allActive": "all active",
      "foot.inactive": "{n} inactive",
      "foot.ofTotal": "{n}% of total",
      "foot.expiredCount": "{n} expired",
      "foot.noneExpired": "none expired",
      "foot.unlimitedCount": "{n} unlimited",
      "foot.totalQuota": "sum of user quotas",
      "foot.in30": "{n} in 30 days",
      "users.create": "Create user",
      "users.createSub": "The panel user and the app account are created together",
      "users.tabSingle": "Single user",
      "users.tabBulk": "Bulk create",
      "users.createSubmit": "Create user",
      "users.bulkSubmit": "Bulk create",
      "users.list": "Users",
      "users.search": "Search username…",
      "users.empty": "No users yet.",
      "users.filterEmpty": "No user matches that name.",
      "users.count": "{n} users",
      "users.countOf": "{n} of {total} users",
      "users.liveNote": "· with live status",
      "form.username": "Username",
      "form.usernameHint": "letters and digits, 1–32",
      "form.random": "Random",
      "form.password": "Password",
      "form.passwordHint": "at least 8 characters",
      "form.quota": "Quota",
      "form.quotaHint": "GB · 0 = unlimited",
      "form.days": "Validity",
      "form.expireDate": "Expiry date",
      "form.group": "Panel group",
      "form.length": "Random name length",
      "form.note": "Note",
      "form.optional": "optional",
      "form.bulkNoteHint": "optional · applied to every user",
      "form.bulkHint": "Usernames and passwords are generated automatically; the final list is shown with subscription links and a CSV export.",
      "form.count": "Count",
      "form.countHint": "1 to 50",
      "form.quotaEach": "Quota per user",
      "days.30": "30 days",
      "days.60": "60 days",
      "days.90": "90 days",
      "days.180": "180 days",
      "days.365": "365 days",
      "days.custom": "Exact date…",
      "days.never": "Never expires",
      "length.4": "4 characters",
      "length.6": "6 characters",
      "length.8": "8 characters",
      "length.10": "10 characters",
      "result.title": "Last created user",
      "result.none": "No user created yet",
      "result.empty": "Fill in the form and the result will appear here with all the details.",
      "result.caption": "Last created user · {date}",
      "result.random": "random",
      "result.manual": "manual",
      "field.user": "User",
      "field.username": "Username",
      "field.password": "Password",
      "field.plan": "Plan",
      "field.sub": "Subscription link",
      "field.usage": "Usage",
      "field.expiry": "Expiry",
      "field.status": "Status",
      "copy.username": "Copy name",
      "copy.password": "Copy password",
      "copy.link": "Copy link",
      "bulk.title": "Bulk creation result",
      "bulk.copyAll": "Copy all",
      "bulk.csv": "Download CSV",
      "bulk.summary": "{n} of {requested} users created",
      "bulk.summaryErrors": "{n} errors",
      "bulk.rowError": "Row {n}: {message}",
      "bulk.tag": "bulk",
      "status.active": "Active",
      "status.paused": "Paused",
      "status.expired": "Expired",
      "status.limited": "Limited",
      "status.noSub": "No subscription",
      "status.unknown": "Unknown",
      "status.locked": "Locked",
      "edit.title": "Edit user",
      "edit.keepExpiry": "Keep current",
      "edit.keepGroup": "Keep current",
      "edit.noteHint": "optional · empty = unchanged",
      "edit.passwordHint": "empty = unchanged",
      "edit.lock": "Lock sign-in",
      "edit.lockHint": "While locked, the user cannot sign in to the app.",
      "edit.save": "Save",
      "edit.revoke": "New subscription link",
      "edit.revokeConfirm": "Confirm revoke?",
      "edit.revokeHint": "Revoking kills the current subscription link immediately and issues a new one. The user must switch to the new link.",
      "edit.revoked": "Subscription link revoked",
      "edit.saved": "Changes saved",
      "edit.noChanges": "Nothing changed",
      "usage.unavailable": "unavailable",
      "expiry.daysLeft": "{n} days left",
      "expiry.daysAgo": "{n} days ago",
      "settings.panel": "Panel status",
      "settings.panelSub": "Live connection to Pasargard",
      "settings.version": "Panel version",
      "settings.groups": "Groups",
      "settings.defaultGroup": "Default group",
      "settings.subPath": "Subscription path",
      "settings.timeout": "Request timeout",
      "settings.cache": "Result cache",
      "settings.fallbacks": "Fallback addresses",
      "settings.support": "Support",
      "settings.access": "Admin access",
      "settings.accessSub": "Keys the hook reads from env",
      "settings.accessHint": "These values are never sent to the browser; only set / not set is shown.",
      "settings.app": "App update channel",
      "settings.appSub": "Response of",
      "settings.appName": "Version name",
      "settings.appUrl": "APK link",
      "settings.appNotes": "Notes",
      "settings.copyApk": "Copy APK link",
      "settings.appHint": "The app only offers an update when versionCode is greater than the installed build. Set 0 to turn it off.",
      "settings.session": "Session",
      "settings.sessionSub": "Access security",
      "settings.sessionType": "Session type",
      "settings.sessionValue": "PocketBase superuser",
      "settings.tokenStore": "Token storage",
      "settings.lifetime": "Lifetime",
      "settings.lifetimeValue": "until the tab closes",
      "settings.sessionHint": "The token lives only in this tab and is cleared when it closes. Use an SSH tunnel for remote access.",
      "settings.connected": "Connected",
      "settings.error": "Error",
      "settings.unknown": "Unknown",
      "settings.groupsCount": "{n} groups",
      "settings.noGroups": "no groups",
      "settings.panelDefault": "Panel default",
      "settings.millis": "{n} ms",
      "settings.seconds": "{n} s",
      "settings.addresses": "{n} addresses",
      "settings.none": "none",
      "settings.notSet": "not set",
      "settings.active": "active",
      "settings.inactive": "inactive",
      "settings.checkedAt": "Last check: {time}",
      "settings.checkCreds": "Used to create Pasargard users",
      "settings.checkCredsHint": "alternative or addition to user/password login",
      "settings.checkSub": "when the subscription domain differs",
      "settings.checkPanel": "Live panel connection",
      "settings.checkPanelOk": "up",
      "settings.checkPanelBad": "down",
      "settings.okValue": "configured",
      "settings.badValue": "not configured",
      "settings.versionNote": "version {v}",
      "settings.connectedNote": "connected",
      "foot.note": "Magsin · restricted to the system administrator",
      "modal.title": "Delete user",
      "modal.cancel": "Cancel",
      "modal.delete": "Delete",
      "modal.text": "User {name} will be removed from the app and from the Pasargard panel. This cannot be undone.",
      "msg.sessionExpired": "Your session has expired; sign in again.",
      "msg.serverError": "Server error",
      "msg.loginFailed": "Sign in failed.",
      "msg.loginExpired": "Session expired; sign in again.",
      "msg.networkError": "Could not reach the server.",
      "msg.configCreds": "Panel admin access is not configured: set PG_ADMIN_USER and PG_ADMIN_PASS and restart the service.",
      "msg.configSub": "If the subscription domain differs from the panel domain, set PG_SUB_URL_TEMPLATE.",
      "msg.panelPrefix": "Panel: {error}",
      "msg.copyDone": "{label} copied",
      "msg.copyFailed": "Copy failed",
      "msg.refreshDone": "Refreshed",
      "msg.settingsReloaded": "Settings refreshed",
      "msg.signedOut": "Signed out",
      "msg.created": "User {name} created",
      "msg.deleted": "User {name} deleted",
      "msg.bulkCreated": "{n} of {requested} users created",
      "msg.connectionOk": "Connection is up",
      "msg.connectionFail": "Panel connection failed: {error}",
      "msg.panelVersion": " · panel version {v}",
      "msg.groupCount": " · {n} groups",
      "msg.dateInvalid": "Pick an expiry date.",
      "msg.countInvalid": "Count must be between 1 and 50.",
      "msg.labelValue": "Value",
      "msg.labelSub": "Subscription link",
      "msg.labelList": "List",
      "msg.labelApk": "APK link",
    },
  };

  function t(key) {
    var table = I18N[state.lang] || I18N.fa;
    var text = table[key];
    if (text === undefined) text = I18N.fa[key];
    return text === undefined ? key : text;
  }

  /** t() with {placeholder} substitution. */
  function tf(key, vars) {
    return t(key).replace(/\{(\w+)\}/g, function (match, name) {
      return vars && vars[name] !== undefined ? String(vars[name]) : match;
    });
  }

  // --- formatting ---------------------------------------------------------

  var FA_DIGITS = "۰۱۲۳۴۵۶۷۸۹";

  function locale() {
    return state.lang === "fa" ? "fa-IR" : "en-US";
  }

  function fa(value) {
    if (state.lang !== "fa") return String(value);
    return String(value).replace(/[0-9]/g, function (d) {
      return FA_DIGITS.charAt(Number(d));
    });
  }

  function numberFormat(value) {
    return new Intl.NumberFormat(locale()).format(value);
  }

  function dateFormat(date) {
    return new Intl.DateTimeFormat(locale(), {
      year: "numeric",
      month: "short",
      day: "numeric",
    }).format(date);
  }

  function fullDateFormat(date) {
    return new Intl.DateTimeFormat(locale(), { dateStyle: "full" }).format(date);
  }

  function timeFormat(date) {
    return new Intl.DateTimeFormat(locale(), { hour: "2-digit", minute: "2-digit" }).format(date);
  }

  function formatBytes(bytes) {
    var n = Number(bytes);
    if (!isFinite(n)) return "—";
    if (n <= 0) return fa("0");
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
    return fa(dateFormat(d));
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
    if (!button) return;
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
        toast(tf("msg.copyDone", { label: label }));
      })
      .catch(function () {
        toast(t("msg.copyFailed"), true);
      });
  }

  // --- theme & language ---------------------------------------------------

  function applyTheme() {
    document.documentElement.dataset.theme = state.theme;
    var isDark = state.theme === "dark";
    var meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute("content", isDark ? "#08070d" : "#f4f2fb");

    document.querySelectorAll(".theme-toggle, #login-theme").forEach(function (button) {
      var icon = button.querySelector(".theme-icon");
      var label = button.querySelector(".theme-label");
      if (icon) icon.textContent = isDark ? "☀" : "☾";
      if (label) label.textContent = isDark ? t("theme.light") : t("theme.dark");
    });
  }

  function setTheme(theme) {
    state.theme = theme === "light" ? "light" : "dark";
    localStorage.setItem(THEME_KEY, state.theme);
    applyTheme();
  }

  function toggleTheme() {
    setTheme(state.theme === "dark" ? "light" : "dark");
  }

  function applyI18n() {
    document.documentElement.lang = state.lang;
    document.documentElement.dir = state.lang === "fa" ? "rtl" : "ltr";
    document.title = "Magsin · " + t("brand.sub");

    document.querySelectorAll("[data-i18n]").forEach(function (el) {
      el.textContent = t(el.dataset.i18n);
    });
    document.querySelectorAll("[data-i18n-ph]").forEach(function (el) {
      el.setAttribute("placeholder", t(el.dataset.i18nPh));
    });
    document.querySelectorAll(".seg-btn[id^='lang-'], .seg-btn[id^='login-lang-']").forEach(function (btn) {
      var active = btn.id.slice(-2) === state.lang;
      btn.classList.toggle("active", active);
      btn.setAttribute("aria-pressed", String(active));
    });
  }

  function setLang(lang) {
    state.lang = lang === "en" ? "en" : "fa";
    localStorage.setItem(LANG_KEY, state.lang);
    applyI18n();
    applyTheme();
    updatePaneHeading();
    if (state.meta) {
      renderMeta();
      renderSettings();
    }
    if (state.stats) renderStats();
    if (state.usersLoaded) renderUsers();
    if (state.lastResult) renderResult(state.lastResult);
    if (state.lastBulk) renderBulk(state.lastBulk);
    if (pendingDelete) paintModalText(pendingDelete);
    if (state.edit) {
      var keptGroup = $("e-group").value;
      fillEditGroups(keptGroup ? [keptGroup] : []);
      setRevokeArmed($("edit-revoke").dataset.armed === "1");
    }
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
        var unauthorized = new Error(t("msg.sessionExpired"));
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
          var error = new Error((data && data.message) || t("msg.serverError"));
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
          if (!res.ok || !data.token) throw new Error(data.message || t("msg.loginFailed"));
          state.token = data.token;
          sessionStorage.setItem(TOKEN_KEY, data.token);
          $("login-password").value = "";
          $("login-view").classList.add("hidden");
          $("panel-view").classList.remove("hidden");
          boot();
        });
      })
      .catch(function (err) {
        showError("login-error", err.message === "Failed to fetch" ? t("msg.networkError") : err.message);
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
    if (expired) showError("login-error", t("msg.loginExpired"));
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
        none.textContent = t("settings.panelDefault");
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
      text.textContent =
        t("status.connected") + (groups.length ? " · " + fa(groups.length) + " " + t("settings.groups") : "");
    } else {
      pill.className = "pill bad";
      text.textContent = t("status.unavailable");
    }

    var banner = $("config-banner");
    var messages = [];
    if (meta.configured && !meta.configured.admin_credentials && !meta.configured.admin_token) {
      messages.push(t("msg.configCreds"));
    }
    if (meta.configured && !meta.configured.sub_template) {
      messages.push(t("msg.configSub"));
    }
    if (meta.panel_error) messages.push(tf("msg.panelPrefix", { error: meta.panel_error }));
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
      pillText.textContent = t("settings.connected");
    } else if (meta.panel_error) {
      pill.className = "pill bad";
      pillText.textContent = t("settings.error");
    } else {
      pill.className = "pill neutral";
      pillText.textContent = t("settings.unknown");
    }

    $("set-version").textContent = panel.version || "—";
    $("set-groups").textContent = groups.length
      ? tf("settings.groupsCount", { n: fa(numberFormat(groups.length)) })
      : t("settings.noGroups");

    var defaultId = meta.defaults && meta.defaults.group_id;
    var defaultGroup = null;
    groups.forEach(function (group) {
      if (String(group.id) === String(defaultId)) defaultGroup = group;
    });
    $("set-default-group").textContent = defaultGroup
      ? defaultGroup.name || String(defaultGroup.id)
      : t("settings.panelDefault");

    var subPath = (meta.defaults && meta.defaults.sub_path) || "sub";
    $("set-subpath").textContent = "/" + subPath + "/";
    $("set-timeout").textContent =
      typeof runtime.timeout_ms === "number" ? tf("settings.millis", { n: fa(runtime.timeout_ms) }) : "—";
    $("set-cache").textContent =
      typeof runtime.cache_ttl === "number" ? tf("settings.seconds", { n: fa(runtime.cache_ttl) }) : "—";
    $("set-fallbacks").textContent = runtime.fallback_count
      ? tf("settings.addresses", { n: fa(runtime.fallback_count) })
      : t("settings.none");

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
        hint: t("settings.checkCreds"),
      },
      {
        label: "PG_ADMIN_TOKEN",
        ok: !!configured.admin_token,
        hint: t("settings.checkCredsHint"),
      },
      {
        label: "PG_SUB_URL_TEMPLATE",
        ok: !!configured.sub_template,
        hint: t("settings.checkSub"),
      },
      {
        label: t("settings.checkPanel"),
        ok: !!meta.panel_ok,
        hint: meta.panel_error || (panel.version ? tf("settings.versionNote", { v: panel.version }) : t("settings.connectedNote")),
        okText: t("settings.checkPanelOk"),
        badText: t("settings.checkPanelBad"),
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
        ? check.okText || t("settings.okValue")
        : check.badText || t("settings.badValue");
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
      appText.textContent = t("settings.active");
    } else {
      appPill.className = "pill neutral";
      appText.textContent = t("settings.inactive");
    }
    $("set-app-code").textContent = code > 0 ? fa(code) : fa("0");
    $("set-app-name").textContent = app.version_name || "—";
    $("set-app-url").textContent = app.apk_url || t("settings.notSet");
    $("set-app-notes").textContent = app.notes || "—";
    $("set-app-copy").classList.toggle("hidden", !app.apk_url);

    $("set-checked").textContent = state.metaAt
      ? tf("settings.checkedAt", { time: fa(timeFormat(new Date(state.metaAt))) })
      : "—";
  }

  function reloadMeta() {
    return api("/meta")
      .then(function (meta) {
        state.meta = meta;
        state.metaAt = Date.now();
        renderMeta();
        renderSettings();
      })
      .catch(function (err) {
        if (err.status !== 401) toast(err.message, true);
      });
  }

  // --- stats --------------------------------------------------------------

  function renderStats() {
    var stats = state.stats || {};
    var totals = stats.totals || {};

    $("s-users").textContent = fa(numberFormat(totals.users || 0));
    $("s-users-foot").textContent =
      (totals.paused || 0) > 0 ? tf("foot.inactive", { n: fa(totals.paused) }) : t("foot.allActive");

    $("s-active").textContent = fa(numberFormat(totals.active || 0));
    $("s-active-foot").textContent =
      (totals.users || 0) > 0
        ? tf("foot.ofTotal", { n: fa(Math.round(((totals.active || 0) / totals.users) * 100)) })
        : "—";

    $("s-expiring").textContent = fa(numberFormat(totals.expiring_7d || 0));
    $("s-expiring-foot").textContent =
      (totals.expired || 0) > 0 ? tf("foot.expiredCount", { n: fa(totals.expired) }) : t("foot.noneExpired");

    $("s-quota").textContent = formatBytes(totals.quota_bytes || 0);
    $("s-quota-foot").textContent =
      (totals.unlimited || 0) > 0 ? tf("foot.unlimitedCount", { n: fa(totals.unlimited) }) : t("foot.totalQuota");

    $("s-new").textContent = fa(numberFormat(totals.created_7d || 0));
    $("s-new-foot").textContent = tf("foot.in30", { n: fa(numberFormat(totals.created_30d || 0)) });

    var userCount = Number(totals.users || 0);
    function share(part) {
      return userCount > 0 ? Math.round((Number(part || 0) / userCount) * 100) : 0;
    }

    $("s-paused").textContent = fa(numberFormat(totals.paused || 0));
    $("s-paused-foot").textContent = tf("foot.ofTotal", { n: fa(share(totals.paused)) });

    $("s-expired").textContent = fa(numberFormat(totals.expired || 0));
    $("s-expired-foot").textContent = tf("foot.ofTotal", { n: fa(share(totals.expired)) });

    $("s-nosub").textContent = fa(numberFormat(totals.without_subscription || 0));
    $("s-nosub-foot").textContent = tf("foot.ofTotal", { n: fa(share(totals.without_subscription)) });

    $("s-unlimited").textContent = fa(numberFormat(totals.unlimited || 0));
    $("s-unlimited-foot").textContent = tf("foot.ofTotal", { n: fa(share(totals.unlimited)) });

    var activeShare = share(totals.active);
    $("m-active").textContent = fa(activeShare) + (state.lang === "fa" ? "٪" : "%");
    $("m-active-fill").style.width = Math.min(100, activeShare) + "%";

    var limitedShare = share(userCount - Number(totals.unlimited || 0));
    $("m-quota").textContent =
      fa(limitedShare) + (state.lang === "fa" ? "٪" : "%") + " · " + formatBytes(totals.quota_bytes || 0);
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
        (isNaN(pointDate.getTime()) ? fa(point.date) : fullDateFormat(pointDate)) +
        " · " +
        fa(point.count) +
        " " +
        t("stats.chartLegend");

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
    if (panel.ok) {
      note.push(t("status.connected") + (panel.version ? tf("settings.versionNote", { v: panel.version }) : ""));
    } else if (panel.error) {
      note.push(t("status.unavailable") + " · " + panel.error);
    }
    if (state.statsAt) {
      note.push(tf("settings.checkedAt", { time: fa(timeFormat(new Date(state.statsAt))) }));
    }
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
    if (user.is_locked) return { text: t("status.locked"), cls: "bad" };
    var live = user.live || {};
    if (live.error === "no_subscription") return { text: t("status.noSub"), cls: "bad" };
    if (live.error) return { text: t("status.unknown"), cls: "warn" };
    if (!user.is_active) return { text: t("status.paused"), cls: "neutral" };
    if (live.can_connect === false) {
      return { text: live.status === "expired" ? t("status.expired") : t("status.limited"), cls: "bad" };
    }
    return { text: t("status.active"), cls: "good" };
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
      return cell(t("field.usage"), live.error === "no_subscription" ? "—" : t("usage.unavailable"));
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
    // An unlimited plan has no meaningful percentage, so skip the empty track.
    if (limit > 0) wrap.appendChild(track);
    return cell(t("field.usage"), wrap);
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
        meta.textContent = t("bulk.tag");
        userWrap.appendChild(meta);
      }
      tr.appendChild(cell(t("field.user"), userWrap));

      var plan = document.createElement("span");
      plan.dir = "ltr";
      plan.className = "nowrap-ltr";
      plan.textContent = user.plan_note || "—";
      tr.appendChild(cell(t("field.plan"), plan));
      tr.appendChild(usageCell(user));

      var expire = document.createElement("div");
      expire.className = "expiry";
      expire.textContent = formatDate(user.expire_at);
      var live = user.live || {};
      var left = typeof live.days_left === "number" ? live.days_left : daysLeft(user.expire_at);
      if (left !== null && user.expire_at) {
        var days = document.createElement("span");
        days.className = "days";
        days.textContent =
          left >= 0
            ? tf("expiry.daysLeft", { n: fa(left) })
            : tf("expiry.daysAgo", { n: fa(Math.abs(left)) });
        expire.appendChild(days);
      }
      tr.appendChild(cell(t("field.expiry"), expire));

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
      tr.appendChild(cell(t("field.status"), pill));

      var actions = document.createElement("div");
      actions.className = "row-actions";
      actions.style.marginTop = "0";
      if (user.subscription_url) {
        var copyBtn = document.createElement("button");
        copyBtn.type = "button";
        copyBtn.className = "btn mini";
        copyBtn.dataset.action = "copy";
        copyBtn.dataset.url = user.subscription_url;
        copyBtn.textContent = t("action.copyLink");
        actions.appendChild(copyBtn);
      }
      var editBtn = document.createElement("button");
      editBtn.type = "button";
      editBtn.className = "btn mini";
      editBtn.dataset.action = "edit";
      editBtn.dataset.id = user.id;
      editBtn.textContent = t("action.edit");
      actions.appendChild(editBtn);
      var deleteBtn = document.createElement("button");
      deleteBtn.type = "button";
      deleteBtn.className = "btn mini";
      deleteBtn.dataset.action = "delete";
      deleteBtn.dataset.id = user.id;
      deleteBtn.dataset.username = user.username;
      deleteBtn.textContent = t("action.delete");
      actions.appendChild(deleteBtn);
      tr.appendChild(cell("", actions));

      body.appendChild(tr);
    });

    $("users-empty").classList.toggle("hidden", rows.length > 0);
    $("users-empty").textContent = filter ? t("users.filterEmpty") : t("users.empty");
    $("users-count").textContent =
      (state.total > state.users.length
        ? tf("users.countOf", { n: fa(state.users.length), total: fa(state.total) })
        : tf("users.count", { n: fa(state.users.length) })) +
      " " +
      t("users.liveNote");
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
    state.lastResult = payload;
    var user = payload.user || {};
    $("result-caption").textContent = tf("result.caption", { date: formatDate(new Date().toISOString()) });
    $("r-username").textContent = payload.credentials.username;
    $("r-password").textContent = payload.credentials.password;
    $("r-plan").textContent = user.plan_note || "—";
    $("r-sub").textContent = (payload.panel && payload.panel.subscription_url) || "—";
    $("result-body").classList.remove("hidden");
    $("result-empty").classList.add("hidden");
    var badge = $("result-badge");
    badge.classList.remove("hidden");
    badge.textContent =
      payload.generated && payload.generated.username ? t("result.random") : t("result.manual");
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
      showError("create-error", t("msg.dateInvalid"));
      return;
    }

    setLoading(button, true);
    api("/users", { method: "POST", body: body })
      .then(function (data) {
        renderResult(data);
        $("f-username").value = "";
        $("f-password").value = "";
        $("f-note").value = "";
        toast(tf("msg.created", { name: data.credentials.username }));
        return Promise.all([loadUsers(), loadStats()]);
      })
      .catch(function (err) {
        showError("create-error", err.message);
      })
      .then(function () {
        setLoading(button, false, t("users.createSubmit"));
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
      showError("bulk-error", t("msg.countInvalid"));
      return;
    }
    if (body.expire_date === "") {
      showError("bulk-error", t("msg.dateInvalid"));
      return;
    }

    setLoading(button, true);
    var label = button.textContent;
    button.textContent = "…";

    api("/users/bulk", { method: "POST", body: body })
      .then(function (data) {
        state.bulkRows = data.created || [];
        renderBulk(data);
        toast(tf("msg.bulkCreated", { n: fa(state.bulkRows.length), requested: fa(data.requested) }));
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
    state.lastBulk = data;
    var card = $("bulk-result-card");
    card.classList.remove("hidden");

    var body = $("bulk-body");
    body.innerHTML = "";
    (data.created || []).forEach(function (item, index) {
      var tr = document.createElement("tr");
      tr.appendChild(cell("#", fa(index + 1)));

      var name = document.createElement("code");
      name.textContent = item.credentials.username;
      tr.appendChild(cell(t("field.username"), name));

      var pass = document.createElement("code");
      pass.textContent = item.credentials.password;
      tr.appendChild(cell(t("field.password"), pass));

      var bulkPlan = document.createElement("span");
      bulkPlan.dir = "ltr";
      bulkPlan.textContent = item.user.plan_note || "—";
      tr.appendChild(cell(t("field.plan"), bulkPlan));

      var link = document.createElement("div");
      link.className = "row-actions";
      link.style.marginTop = "0";
      var copy = document.createElement("button");
      copy.type = "button";
      copy.className = "btn mini";
      copy.dataset.action = "copy";
      copy.dataset.url = item.panel.subscription_url;
      copy.textContent = t("action.copyLink");
      link.appendChild(copy);
      tr.appendChild(cell(t("field.sub"), link));

      body.appendChild(tr);
    });

    var summary = tf("bulk.summary", {
      n: fa((data.created || []).length),
      requested: fa(data.requested),
    });
    if (data.errors && data.errors.length) summary += " · " + tf("bulk.summaryErrors", { n: fa(data.errors.length) });
    $("bulk-summary").textContent = summary;

    var errors = $("bulk-errors");
    errors.innerHTML = "";
    if (data.errors && data.errors.length) {
      data.errors.forEach(function (item) {
        var row = document.createElement("div");
        row.textContent = tf("bulk.rowError", { n: fa(item.index), message: item.message });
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

  // --- edit ---------------------------------------------------------------

  var GB_BYTES = 1024 * 1024 * 1024;
  var revokeTimer = null;

  function gbFromBytes(bytes) {
    var gb = Number(bytes || 0) / GB_BYTES;
    return Math.round(gb * 100) / 100;
  }

  /** Group list for the edit form; "keep" stays selected when unknown. */
  function fillEditGroups(selectedIds) {
    var select = $("e-group");
    var groups = (state.meta && state.meta.groups) || [];
    select.innerHTML = "";

    var keep = document.createElement("option");
    keep.value = "";
    keep.textContent = t("edit.keepGroup");
    select.appendChild(keep);

    groups.forEach(function (group) {
      var option = document.createElement("option");
      option.value = group.id;
      option.textContent = group.name || String(group.id);
      if (selectedIds.indexOf(String(group.id)) !== -1) option.selected = true;
      select.appendChild(option);
    });
  }

  /** Revoking is destructive, so the button needs a second click to confirm. */
  function setRevokeArmed(armed) {
    var button = $("edit-revoke");
    if (!button) return;
    button.dataset.armed = armed ? "1" : "";
    button.classList.toggle("danger", armed);
    button.textContent = t(armed ? "edit.revokeConfirm" : "edit.revoke");
  }

  function openEdit(id) {
    showError("edit-error", "");
    state.edit = null;

    api("/users/" + encodeURIComponent(id))
      .then(function (data) {
        var user = data.user || {};
        var panel = data.panel || null;
        var groupIds = panel && panel.group_ids ? panel.group_ids.map(String) : [];

        state.edit = {
          id: user.id,
          user: user,
          initialGb: gbFromBytes(user.data_limit_bytes),
          initialGroup: groupIds[0] || "",
        };

        $("edit-username").textContent = user.username;
        $("e-gb").value = gbFromBytes(user.data_limit_bytes);
        $("e-expire-preset").value = "keep";
        $("e-expire-date-wrap").classList.add("hidden");
        $("e-expire-date").value = user.expire_at ? String(user.expire_at).slice(0, 10) : "";
        fillEditGroups(groupIds);
        $("e-note").value = "";
        $("e-password").value = "";
        $("e-lock").checked = !!user.is_locked;
        setRevokeArmed(false);
        $("edit-modal").classList.remove("hidden");
        syncBodyLock();
        $("e-gb").focus();
      })
      .catch(function (err) {
        toast(err.message, true);
      });
  }

  function closeEdit() {
    state.edit = null;
    clearTimeout(revokeTimer);
    $("edit-modal").classList.add("hidden");
    syncBodyLock();
  }

  /** Sends only the fields the admin actually changed. */
  function saveEdit() {
    var edit = state.edit;
    if (!edit) return;

    var button = $("edit-save");
    var body = {};

    var gb = Number($("e-gb").value);
    if (!isFinite(gb) || gb < 0) gb = 0;
    if (Math.abs(gb - edit.initialGb) > 1e-6) body.data_limit_gb = gb;

    var preset = $("e-expire-preset").value;
    if (preset === "never") {
      body.expire_never = true;
    } else if (preset === "custom") {
      var date = $("e-expire-date").value;
      if (!date) {
        showError("edit-error", t("msg.dateInvalid"));
        return;
      }
      body.expire_date = date;
    } else if (preset !== "keep") {
      body.expire_days = Number(preset);
    }

    var group = $("e-group").value;
    if (group && group !== edit.initialGroup) body.group_ids = [group];

    var note = $("e-note").value.trim();
    if (note) body.note = note;
    var password = $("e-password").value;
    if (password) body.password = password;
    body.is_locked = $("e-lock").checked;

    showError("edit-error", "");
    setLoading(button, true, t("edit.save"));
    api("/users/" + encodeURIComponent(edit.id), { method: "PATCH", body: body })
      .then(function () {
        closeEdit();
        toast(t("edit.saved"));
        return Promise.all([loadUsers(), loadStats()]);
      })
      .catch(function (err) {
        showError("edit-error", err.message);
      })
      .then(function () {
        setLoading(button, false, t("edit.save"));
      });
  }

  function revokeSubscription() {
    var edit = state.edit;
    if (!edit) return;

    var button = $("edit-revoke");
    if (button.dataset.armed !== "1") {
      setRevokeArmed(true);
      clearTimeout(revokeTimer);
      revokeTimer = setTimeout(function () {
        setRevokeArmed(false);
      }, 5000);
      return;
    }

    clearTimeout(revokeTimer);
    setRevokeArmed(false);
    showError("edit-error", "");
    setLoading(button, true);

    api("/users/" + encodeURIComponent(edit.id) + "/revoke-sub", { method: "POST" })
      .then(function (data) {
        if (data && data.subscription_url) edit.user.subscription_url = data.subscription_url;
        toast(t("edit.revoked"));
        return Promise.all([loadUsers(), loadStats()]);
      })
      .catch(function (err) {
        showError("edit-error", err.message);
      })
      .then(function () {
        setLoading(button, false, t("edit.revoke"));
      });
  }

  // --- delete -------------------------------------------------------------

  var pendingDelete = null;

  function paintModalText(target) {
    $("modal-text").textContent = tf("modal.text", { name: target.username });
  }

  function askDelete(username, id) {
    pendingDelete = { username: username, id: id };
    paintModalText(pendingDelete);
    $("modal").classList.remove("hidden");
    syncBodyLock();
    $("modal-confirm").focus();
  }

  function closeModal() {
    pendingDelete = null;
    $("modal").classList.add("hidden");
    syncBodyLock();
  }

  /** Keeps the page behind a dialog from scrolling on phones. */
  function syncBodyLock() {
    var open = !$("modal").classList.contains("hidden") || !$("edit-modal").classList.contains("hidden");
    document.body.classList.toggle("modal-open", open);
  }

  function confirmDelete() {
    if (!pendingDelete) return;
    var target = pendingDelete;
    var button = $("modal-confirm");
    setLoading(button, true, t("modal.delete"));

    api("/users/" + encodeURIComponent(target.id), { method: "DELETE" })
      .then(function () {
        closeModal();
        toast(tf("msg.deleted", { name: target.username }));
        return Promise.all([loadUsers(), loadStats()]);
      })
      .catch(function (err) {
        toast(err.message, true);
      })
      .then(function () {
        setLoading(button, false, t("modal.delete"));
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

  var PANE_META = {
    stats: { title: "nav.stats", sub: "pane.statsSub" },
    users: { title: "nav.users", sub: "pane.usersSub" },
    settings: { title: "nav.settings", sub: "pane.settingsSub" },
  };

  function updatePaneHeading() {
    var meta = PANE_META[state.pane] || PANE_META.stats;
    var title = $("pane-title");
    var sub = $("pane-sub");
    if (title) title.textContent = t(meta.title);
    if (sub) sub.textContent = t(meta.sub);
  }

  /** Sidebar navigation: one section visible at a time, restored per browser tab. */
  function showPane(name) {
    if (PANES.indexOf(name) === -1) name = "stats";
    state.pane = name;
    sessionStorage.setItem(PANE_KEY, name);
    setDrawer(false);

    PANES.forEach(function (key) {
      var pane = $("pane-" + key);
      if (pane) pane.classList.toggle("hidden", key !== name);
    });

    var links = document.querySelectorAll(".side-nav .side-link");
    for (var i = 0; i < links.length; i++) {
      var active = links[i].dataset.pane === name;
      links[i].classList.toggle("active", active);
      links[i].setAttribute("aria-selected", String(active));
    }

    updatePaneHeading();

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
          t("msg.connectionOk") +
            (data.system && data.system.version ? tf("msg.panelVersion", { v: data.system.version }) : "") +
            (data.groups && data.groups.length ? tf("msg.groupCount", { n: fa(data.groups.length) }) : "")
        );
        return api("/meta").then(function (meta) {
          state.meta = meta;
          renderMeta();
          renderSettings();
        });
      })
      .catch(function (err) {
        toast(tf("msg.connectionFail", { error: err.message }), true);
      })
      .then(function () {
        setLoading(button, false, t("action.ping"));
      });
  }

  // --- wiring -------------------------------------------------------------

  /** Off-canvas sidebar on phones; a no-op on desktop. */
  function setDrawer(open) {
    var sidebar = $("sidebar");
    var backdrop = $("side-backdrop");
    var toggle = $("menu-toggle");
    if (!sidebar || !backdrop || !toggle) return;
    sidebar.classList.toggle("open", open);
    backdrop.classList.toggle("open", open);
    toggle.setAttribute("aria-expanded", String(open));
    document.body.classList.toggle("drawer-open", open);
  }

  document.addEventListener("DOMContentLoaded", function () {
    applyI18n();
    applyTheme();
    updatePaneHeading();

    $("login-form").addEventListener("submit", signIn);
    $("btn-logout").addEventListener("click", function () {
      signOut(false);
      toast(t("msg.signedOut"));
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
        copyWithToast($(button.dataset.copy).textContent, t("msg.labelValue"));
      });
    });

    $("users-body").addEventListener("click", function (event) {
      var button = event.target.closest("button[data-action]");
      if (!button) return;
      if (button.dataset.action === "copy") {
        copyWithToast(button.dataset.url, t("msg.labelSub"));
      } else if (button.dataset.action === "edit") {
        openEdit(button.dataset.id);
      } else if (button.dataset.action === "delete") {
        askDelete(button.dataset.username, button.dataset.id);
      }
    });

    $("bulk-body").addEventListener("click", function (event) {
      var button = event.target.closest("button[data-action='copy']");
      if (button) copyWithToast(button.dataset.url, t("msg.labelSub"));
    });

    $("btn-bulk-copy").addEventListener("click", function () {
      if (!state.bulkRows.length) return;
      copyWithToast(bulkPlainText(), t("msg.labelList"));
    });
    $("btn-bulk-csv").addEventListener("click", downloadBulkCsv);

    // sidebar navigation
    document.querySelectorAll(".side-nav .side-link").forEach(function (link) {
      link.addEventListener("click", function () {
        showPane(link.dataset.pane);
      });
    });

    $("menu-toggle").addEventListener("click", function () {
      setDrawer(!$("sidebar").classList.contains("open"));
    });
    $("side-backdrop").addEventListener("click", function () {
      setDrawer(false);
    });
    window.addEventListener("resize", function () {
      if (window.innerWidth > 980) setDrawer(false);
    });

    // language & theme
    document.querySelectorAll("#lang-fa, #login-lang-fa").forEach(function (btn) {
      btn.addEventListener("click", function () {
        setLang("fa");
      });
    });
    document.querySelectorAll("#lang-en, #login-lang-en").forEach(function (btn) {
      btn.addEventListener("click", function () {
        setLang("en");
      });
    });
    document.querySelectorAll("#theme-toggle, #login-theme").forEach(function (btn) {
      btn.addEventListener("click", toggleTheme);
    });

    $("btn-refresh").addEventListener("click", function () {
      var button = $("btn-refresh");
      setLoading(button, true, t("action.refresh"));
      Promise.all([loadUsers(), loadStats()]).then(function () {
        setLoading(button, false, t("action.refresh"));
        toast(t("msg.refreshDone"));
      });
    });

    $("btn-stats-refresh").addEventListener("click", function () {
      var button = $("btn-stats-refresh");
      setLoading(button, true, t("action.refresh"));
      loadStats().then(function () {
        setLoading(button, false, t("action.refresh"));
      });
    });

    $("set-reload").addEventListener("click", function () {
      var button = $("set-reload");
      setLoading(button, true, t("action.refresh"));
      Promise.all([reloadMeta(), loadStats()]).then(function () {
        setLoading(button, false, t("action.refresh"));
        toast(t("msg.settingsReloaded"));
      });
    });

    $("set-ping").addEventListener("click", function () {
      pingPanel($("set-ping"));
    });

    $("set-logout").addEventListener("click", function () {
      signOut(false);
      toast(t("msg.signedOut"));
    });

    $("set-app-copy").addEventListener("click", function () {
      var app = (state.meta && state.meta.runtime && state.meta.runtime.app) || {};
      if (app.apk_url) copyWithToast(app.apk_url, t("msg.labelApk"));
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
    $("edit-save").addEventListener("click", saveEdit);
    $("edit-cancel").addEventListener("click", closeEdit);
    $("edit-close").addEventListener("click", closeEdit);
    $("edit-revoke").addEventListener("click", revokeSubscription);
    $("edit-modal").addEventListener("click", function (event) {
      if (event.target === $("edit-modal")) closeEdit();
    });
    $("e-expire-preset").addEventListener("change", function () {
      $("e-expire-date-wrap").classList.toggle("hidden", this.value !== "custom");
    });
    $("e-random-password").addEventListener("click", function () {
      $("e-password").value = randomString(PASSWORD_ALPHABET, 14);
    });
    document.addEventListener("keydown", function (event) {
      if (event.key !== "Escape") return;
      if (!$("edit-modal").classList.contains("hidden")) closeEdit();
      else if (!$("modal").classList.contains("hidden")) closeModal();
      else if ($("sidebar").classList.contains("open")) setDrawer(false);
    });

    if (state.token) boot();
  });
})();
