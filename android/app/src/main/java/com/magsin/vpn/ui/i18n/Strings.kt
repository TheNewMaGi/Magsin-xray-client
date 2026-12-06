package com.magsin.vpn.ui.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.magsin.vpn.data.prefs.AppLanguage
import com.magsin.vpn.ui.util.Formats
import com.magsin.vpn.vpn.VpnErrorCode

/**
 * Every user-visible string in one place, in both languages.
 *
 * Screens read [strings] instead of hard-coding text, so switching language in
 * Account repaints the whole tree without restarting anything.
 */
class MagsinStrings(val language: AppLanguage) {

    private val fa = language == AppLanguage.FA

    /** Persian numerals only make sense in the Persian UI. */
    fun digits(value: String): String = if (fa) Formats.persianDigits(value) else value

    fun digits(value: Number): String = digits(value.toString())

    // --- navigation -------------------------------------------------------
    val navHome = if (fa) "خانه" else "Home"
    val navServers = if (fa) "سرورها" else "Servers"
    val navAccount = if (fa) "حساب" else "Account"

    // --- login ------------------------------------------------------------
    val loginTitle = if (fa) "ورود به Magsin" else "Sign in to Magsin"
    val loginSubtitle = if (fa) {
        "نام کاربری و رمز عبوری که از پشتیبانی گرفته‌اید را وارد کنید."
    } else {
        "Enter the username and password you received from support."
    }
    val loginUsername = if (fa) "نام کاربری" else "Username"
    val loginPassword = if (fa) "رمز عبور" else "Password"
    val loginButton = if (fa) "ورود" else "Sign in"
    val loginNoAccount = if (fa) "اشتراک ندارید؟" else "No subscription yet?"
    val loginContactSupport = if (fa) "تماس با پشتیبانی" else "Contact support"
    val secureConnection = if (fa) "اتصال امن و رمزنگاری‌شده" else "Secure, encrypted connection"

    // --- home -------------------------------------------------------------
    val badgeConnected = if (fa) "متصل" else "On"
    val currentServer = if (fa) "سرور فعلی" else "Current server"
    val noServerSelected = if (fa) "سروری انتخاب نشده" else "No server selected"
    val change = if (fa) "تغییر" else "Change"
    val download = if (fa) "دانلود" else "Download"
    val upload = if (fa) "آپلود" else "Upload"
    val usage = if (fa) "حجم مصرفی" else "Data used"
    val noExpiry = if (fa) "بدون تاریخ انقضا" else "No expiry"
    val liveTraffic = if (fa) "ترافیک لحظه‌ای" else "Live traffic"
    val sessionTraffic = if (fa) "ترافیک این اتصال" else "This session"
    val remaining = if (fa) "باقی‌مانده" else "Remaining"
    val connection = if (fa) "اتصال" else "Connection"

    fun daysLeft(days: Int) = if (fa) {
        "${digits(days)} روز تا پایان اشتراک"
    } else {
        "$days ${if (days == 1) "day" else "days"} left"
    }

    val statusConnected = if (fa) "متصل است" else "Connected"
    val statusConnecting = if (fa) "در حال اتصال…" else "Connecting…"
    val statusDisconnecting = if (fa) "در حال قطع…" else "Disconnecting…"
    val statusDisconnected = if (fa) "قطع است" else "Disconnected"
    val tapToConnect = if (fa) "برای اتصال لمس کنید" else "Tap to connect"
    val tapToDisconnect = if (fa) "برای قطع اتصال لمس کنید" else "Tap to disconnect"

    val blockExpired = if (fa) "اشتراک شما منقضی شده است" else "Your subscription has expired"
    val blockLimited = if (fa) "حجم اشتراک شما به پایان رسیده است" else "Your data limit is used up"
    val blockDisabled = if (fa) "اشتراک شما غیرفعال است" else "Your subscription is disabled"
    val blockInactive = if (fa) "اشتراک شما فعال نیست" else "Your subscription is not active"
    val vpnPermissionError = if (fa) {
        "برای اتصال، اجازه ساخت VPN لازم است."
    } else {
        "VPN permission is required to connect."
    }

    /**
     * Tunnel failures come from the service as stable codes, so the same
     * failure reads correctly in either language.
     */
    fun vpnError(code: String, detail: String?): String = when (code) {
        VpnErrorCode.INVALID_LINK ->
            if (fa) "کانفیگ سرور نامعتبر است." else "This server config is not valid."

        VpnErrorCode.UNSUPPORTED_CONFIG ->
            if (fa) "این کانفیگ توسط هسته پشتیبانی نمی‌شود." else "This config is not supported by the core."

        VpnErrorCode.NO_ENCRYPTION -> if (fa) {
            "این کانفیگ VLESS بدون رمزنگاری است و نسخهٔ فعلی هسته آن را مسدود می‌کند. کانفیگ دیگری انتخاب کنید."
        } else {
            "This VLESS config has no encryption and the current core blocks it. Pick another config."
        }

        VpnErrorCode.TUN_FAILED -> if (fa) {
            "ساخت رابط VPN ناموفق بود. دسترسی VPN را بررسی کنید."
        } else {
            "Could not create the VPN interface. Check the VPN permission."
        }

        VpnErrorCode.NO_TRAFFIC -> if (fa) {
            "سرور پاسخ داد ولی هیچ داده‌ای رد و بدل نشد: ترنسپورت/هدر این کانفیگ با سرور هم‌خوان نیست."
        } else {
            "The server answered but no data flows: this config's transport/header does not match the server."
        }

        VpnErrorCode.DEVICE_LIMIT -> if (fa) {
            "این حساب روی دستگاه دیگری متصل است. اتصال دیگر را قطع کنید یا با پشتیبانی تماس بگیرید."
        } else {
            "This account is already connected on another device. Disconnect it or contact support."
        }

        VpnErrorCode.NETWORK_LOST -> if (fa) {
            "ارتباط با سرور قطع شد. در حال اتصال مجدد…"
        } else {
            "Lost the server. Reconnecting…"
        }

        VpnErrorCode.RECONNECT_FAILED -> if (fa) {
            "اتصال مجدد ناموفق بود. دوباره تلاش کنید."
        } else {
            "Reconnect failed. Please try again."
        }

        else -> if (fa) {
            if (detail != null) "اتصال به سرور برقرار نشد. ($detail)" else "اتصال به سرور برقرار نشد."
        } else {
            if (detail != null) "Could not connect to the server. ($detail)" else "Could not connect to the server."
        }
    }

    // --- servers ----------------------------------------------------------
    val serversTitle = if (fa) "سرورها" else "Servers"
    val serversEmpty = if (fa) "سروری یافت نشد" else "No servers found"
    fun serversLoaded(count: Int) = if (fa) {
        "از اشتراک شما بارگذاری شد · ${digits(count)} کانفیگ"
    } else {
        "Loaded from your subscription · $count ${if (count == 1) "config" else "configs"}"
    }

    val autoTitle = if (fa) "خودکار (کمترین پینگ)" else "Automatic (lowest ping)"
    val autoSubtitle = if (fa) {
        "بهترین سرور به‌صورت خودکار انتخاب می‌شود"
    } else {
        "The fastest server is picked for you"
    }
    val active = if (fa) "فعال" else "Active"
    val refreshSubscription = if (fa) "به‌روزرسانی اشتراک" else "Refresh subscription"

    /** Re-measures every server's latency without downloading the subscription. */
    val repingServers = if (fa) "پینگ مجدد سرورها" else "Re-check ping"
    val repingInProgress = if (fa) "در حال اندازه‌گیری پینگ…" else "Measuring ping…"
    val retry = if (fa) "تلاش دوباره" else "Try again"

    /** Shown on Home when the subscription itself could not be loaded. */
    val subscriptionLoadFailed = if (fa) {
        "اطلاعات اشتراک شما بارگذاری نشد."
    } else {
        "Your subscription could not be loaded."
    }

    // --- account ----------------------------------------------------------
    val accountTitle = if (fa) "حساب" else "Account"
    val activeSub = if (fa) "اشتراک فعال" else "Subscription active"
    val inactiveSub = if (fa) "اشتراک غیرفعال" else "Subscription inactive"
    val noPlan = if (fa) "بدون پلن" else "No plan"
    fun expiresIn(days: Int) = if (fa) {
        "انقضا: ${digits(days)} روز دیگر"
    } else {
        "Expires in $days ${if (days == 1) "day" else "days"}"
    }

    val killSwitch = if (fa) "کیل‌سوئیچ" else "Kill switch"
    val killSwitchHint = if (fa) {
        "اگر تونل قطع شود، ترافیک مسدود می‌شود"
    } else {
        "Block traffic whenever the tunnel drops"
    }
    val autoReconnect = if (fa) "اتصال مجدد خودکار" else "Auto reconnect"
    val autoReconnectHint = if (fa) {
        "بعد از قطع شدن شبکه، خودکار وصل می‌شود"
    } else {
        "Reconnects on its own after a drop"
    }

    val splitTitle = if (fa) "برنامه‌های خارج از تونل" else "Apps outside the tunnel"
    val splitHint = if (fa) {
        "برنامه‌های انتخاب‌شده مستقیم از اینترنت خودتان استفاده می‌کنند"
    } else {
        "Selected apps use your normal connection"
    }
    val splitEmpty = if (fa) {
        "همهٔ برنامه‌ها از تونل عبور می‌کنند"
    } else {
        "All apps go through the tunnel"
    }
    fun splitCount(count: Int) = if (fa) {
        "${digits(count)} برنامه خارج از تونل"
    } else {
        "$count ${if (count == 1) "app" else "apps"} outside the tunnel"
    }
    val done = if (fa) "انجام شد" else "Done"
    val clearSelection = if (fa) "پاک کردن انتخاب‌ها" else "Clear selection"

    val sectionSecurity = if (fa) "امنیت و شبکه" else "Security & network"
    val sectionAppearance = if (fa) "ظاهر و زبان" else "Appearance & language"
    val sectionSupport = if (fa) "پشتیبانی" else "Support"

    val settingProtocol = if (fa) "پروتکل" else "Protocol"
    val settingSplit = if (fa) "تقسیم ترافیک برنامه‌ها" else "Split tunnelling"
    val settingLanguage = if (fa) "زبان" else "Language"
    val settingTheme = if (fa) "پوسته" else "Appearance"
    val comingSoon = if (fa) "به‌زودی" else "Soon"
    val support = if (fa) "پشتیبانی" else "Support"
    val contact = if (fa) "تماس" else "Contact"

    val themeSystem = if (fa) "سیستم" else "System"
    val themeLight = if (fa) "روشن" else "Light"
    val themeDark = if (fa) "تیره" else "Dark"

    val persianName = "فارسی"
    val englishName = "English"

    // --- referral program --------------------------------------------------
    val sectionInvite = if (fa) "دعوت دوستان" else "Invite friends"
    val inviteTitle = if (fa) "کد دعوت شما" else "Your invite code"
    fun inviteHint(gb: Int) = if (fa) {
        "هر دوستی که با کد شما ثبت‌نام کند، $gb گیگ به اشتراک هر دوی شما اضافه می‌شود."
    } else {
        "Every friend who signs up with your code adds $gb GB to both subscriptions."
    }
    fun inviteStats(invites: Int, gb: Int) = if (fa) {
        "${digits(invites)} دعوت موفق · ${digits(gb)} گیگ هدیه"
    } else {
        "$invites successful invites · $gb GB earned"
    }
    fun inviteBonus(gb: Int) = if (fa) "$gb گیگ هدیه" else "$gb GB bonus"
    val inviteCopy = if (fa) "کپی کد دعوت" else "Copy invite code"
    val inviteCopied = if (fa) "کد دعوت کپی شد" else "Invite code copied"
    val inviteShare = if (fa) "ارسال لینک دعوت" else "Share invite link"
    val inviteShareAction = if (fa) "ارسال" else "Share"
    fun inviteShareText(code: String, link: String, gb: Int) = if (fa) {
        "با کد دعوت من در Magsin ثبت‌نام کن و $gb گیگ حجم هدیه بگیر.\n" +
            "کد دعوت: $code\n$link"
    } else {
        "Sign up to Magsin with my invite code and get a $gb GB bonus.\n" +
            "Invite code: $code\n$link"
    }
    fun inviteShareCode(code: String, gb: Int) = if (fa) {
        "با کد دعوت من در Magsin ثبت‌نام کن و $gb گیگ حجم هدیه بگیر.\nکد دعوت: $code"
    } else {
        "Sign up to Magsin with my invite code and get a $gb GB bonus.\nInvite code: $code"
    }
    val inviteHaveCode = if (fa) "کد دعوت دارم" else "I have an invite code"
    val inviteRedeemHint = if (fa) {
        "اگر دوستی شما را دعوت کرده، کدش را اینجا وارد کنید"
    } else {
        "If a friend invited you, enter their code here"
    }
    val inviteRedeemTitle = if (fa) "ثبت کد دعوت" else "Apply invite code"
    val inviteCodeField = if (fa) "کد دعوت" else "Invite code"
    val inviteRedeem = if (fa) "ثبت کد" else "Apply"
    fun inviteRedeemed(gb: Int) = if (fa) {
        "کد ثبت شد؛ $gb گیگ به اشتراک شما اضافه شد"
    } else {
        "Code applied; $gb GB was added to your subscription"
    }

    /**
     * The same gift, told truthfully: an expired or data-exhausted plan is
     * revived as well, and an unlimited one gains no quota at all.
     */
    fun inviteReward(
        gb: Int,
        reactivated: Boolean,
        renewDays: Int,
        stillBlocked: Boolean,
        unlimited: Boolean,
    ) = when {
        reactivated && unlimited -> if (fa) {
            "کد ثبت شد؛ اشتراک شما نامحدود است و ${digits(renewDays)} روز دیگر فعال شد؛ $gb گیگ به حساب دعوت‌کننده رفت"
        } else {
            "Code applied; your plan is unlimited and active for $renewDays more days - the " +
                "$gb GB went to your friend"
        }
        reactivated -> if (fa) {
            "کد ثبت شد؛ $gb گیگ اضافه شد و اشتراک شما ${digits(renewDays)} روز دیگر فعال شد"
        } else {
            "Code applied; $gb GB added and your plan is active for $renewDays more days"
        }
        stillBlocked -> if (fa) {
            "کد ثبت شد و $gb گیگ اضافه شد، اما اشتراک شما منقضی است؛ برای استفاده تمدید کنید"
        } else {
            "Code applied and $gb GB added, but your plan has expired - renew to use it"
        }
        unlimited -> if (fa) {
            "کد ثبت شد؛ اشتراک شما نامحدود است و $gb گیگ به حساب دعوت‌کننده اضافه شد"
        } else {
            "Code applied; your plan is unlimited, so the $gb GB went to your friend"
        }
        else -> inviteRedeemed(gb)
    }
    val inviteRedeemFailed = if (fa) {
        "ثبت کد انجام نشد. کد را بررسی کنید یا بعداً تلاش کنید."
    } else {
        "Could not apply the code. Check it or try again later."
    }
    val inviteLoadFailed = if (fa) {
        "دریافت کد دعوت ممکن نشد"
    } else {
        "Could not load your invite code"
    }

    // --- login invite field ------------------------------------------------
    val loginInviteLabel = if (fa) "کد دعوت (اختیاری)" else "Invite code (optional)"
    val loginInviteHint = if (fa) {
        "اگر کسی شما را دعوت کرده، کدش را اینجا بزنید"
    } else {
        "If someone invited you, enter their code"
    }

    // --- change password --------------------------------------------------
    val changePassword = if (fa) "تغییر رمز عبور" else "Change password"
    val currentPassword = if (fa) "رمز فعلی" else "Current password"
    val newPassword = if (fa) "رمز جدید" else "New password"
    val confirmNewPassword = if (fa) "تکرار رمز جدید" else "Repeat new password"
    val savePassword = if (fa) "ذخیرهٔ رمز" else "Save password"
    val passwordChanged = if (fa) "رمز عبور تغییر کرد" else "Password changed"
    val passwordMismatch = if (fa) "تکرار رمز جدید یکسان نیست" else "The new passwords do not match"
    val passwordTooShort = if (fa) "رمز جدید باید حداقل ۸ کاراکتر باشد" else "The new password must be at least 8 characters"
    val passwordFailed = if (fa) "تغییر رمز انجام نشد. دوباره تلاش کنید." else "Could not change the password. Try again."
    val passwordHint = if (fa) "حداقل ۸ کاراکتر" else "At least 8 characters"
    val ok = if (fa) "باشه" else "OK"

    val logout = if (fa) "خروج از حساب" else "Sign out"
    val logoutTitle = if (fa) "خروج از حساب" else "Sign out"
    val logoutText = if (fa) {
        "از حساب خود خارج می‌شوید و کانفیگ‌های ذخیره‌شده پاک می‌شوند."
    } else {
        "You will be signed out and the cached configs will be removed."
    }
    val logoutConfirm = if (fa) "خروج" else "Sign out"
    val cancel = if (fa) "انصراف" else "Cancel"

    // --- anti-DPI / leak protection ---------------------------------------
    val fragmentTitle = if (fa) "مقاوم‌سازی اتصال (Fragment)" else "Connection hardening (fragment)"
    val fragmentHint = if (fa) {
        "دست‌دادن TLS را تکه‌تکه می‌کند تا فیلتر SNI رد نشود"
    } else {
        "Splits the TLS handshake so SNI filters cannot match it"
    }
    val fragmentOff = if (fa) "خاموش" else "Off"
    val fragmentLight = if (fa) "سبک" else "Light"
    val fragmentMedium = if (fa) "متوسط" else "Medium"
    val fragmentStrong = if (fa) "قوی" else "Strong"

    val blockIpv6Title = if (fa) "مسدودسازی نشتی IPv6" else "Block IPv6 leaks"
    val blockIpv6Hint = if (fa) {
        "ترافیک IPv6 هم داخل تونل می‌رود تا نشتی نداشته باشید"
    } else {
        "Route IPv6 through the tunnel instead of leaking it"
    }

    // --- diagnostics ------------------------------------------------------
    val diagnostics = if (fa) "گزارش تشخیصی" else "Diagnostics report"
    val diagnosticsHint = if (fa) {
        "آخرین رویدادهای اتصال را برای پشتیبانی می‌فرستد (بدون رمز و آدرس)"
    } else {
        "Sends recent connection events to support (no credentials)"
    }
    val diagnosticsShare = if (fa) "ارسال گزارش" else "Share report"
    val supportSend = if (fa) "ارسال گزارش به پشتیبانی" else "Send report to support"
    val supportSendHint = if (fa) {
        "همین گزارش (بدون لینک و رمز) در پنل پشتیبانی ثبت می‌شود."
    } else {
        "The same report (no link or password) lands in the support panel."
    }
    val supportSendAction = if (fa) "ارسال" else "Send"
    val supportSending = if (fa) "در حال ارسال…" else "Sending…"
    val supportSent = if (fa) "گزارش برای پشتیبانی ارسال شد" else "Report sent to support"
    val supportSendFailed = if (fa) "ارسال نشد؛ اتصال اینترنت را بررسی کنید" else "Could not send; check your connection"

    val testConfig = if (fa) "تست کانفیگ" else "Test config"
    val testRunning = if (fa) "در حال تست…" else "Testing…"
    val testOk = if (fa) "سالم است" else "Works"
    val testStageParse = if (fa) "لینک کانفیگ قابل خواندن نیست." else "The config link cannot be parsed."
    val testStageTcp = if (fa) "پورت سرور پاسخ نمی‌دهد." else "The server port does not answer."
    val testStageHandshake = if (fa) {
        "پورت باز است ولی هندشیک پروکسی انجام نشد (ترنسپورت/هدر)."
    } else {
        "The port is open but the proxy handshake fails (transport/header)."
    }
    fun testDetail(tcpMs: Int?, proxyMs: Int?): String {
        val parts = buildList {
            if (tcpMs != null) add("TCP ${digits(tcpMs)}$ms")
            if (proxyMs != null) add("proxy ${digits(proxyMs)}$ms")
        }
        return parts.joinToString(" · ")
    }

    // --- updates ----------------------------------------------------------
    val updateAvailable = if (fa) "نسخهٔ جدید Magsin موجود است" else "A new Magsin version is available"
    fun updateVersion(name: String) = if (fa) "نسخهٔ $name" else "Version $name"
    val updateAction = if (fa) "دریافت" else "Get"
    val updateLater = if (fa) "بعداً" else "Later"

    // --- usage forecast ---------------------------------------------------
    fun switchedTo(name: String) = if (fa) {
        "به‌طور خودکار به $name سوییچ شد"
    } else {
        "Switched to $name automatically"
    }

    fun newServers(count: Int) = if (fa) {
        "${digits(count)} سرور جدید به اشتراک شما اضافه شد"
    } else {
        "$count new ${if (count == 1) "server" else "servers"} added to your subscription"
    }
    fun forecastDays(days: Int) = if (fa) {
        "با مصرف فعلی حدوداً ${digits(days)} روز دیگر"
    } else {
        "About $days days left at this rate"
    }
    val forecastPending = if (fa) "یک روز استفاده کافی است تا تخمین زده شود" else "One day of usage is needed to estimate"

    // --- misc -------------------------------------------------------------
    val unlimited = if (fa) "نامحدود" else "Unlimited"
    val ms = "ms"
    val mbps = "Mbps"
    val dayShort = if (fa) "روز" else "d"
    val subscription = if (fa) "اشتراک" else "Subscription"
    val plan = if (fa) "پلن" else "Plan"
    val noAccount = if (fa) "کاربر" else "User"

    fun blockReason(reason: String?): String = when (reason) {
        "expired" -> blockExpired
        "limited" -> blockLimited
        "disabled" -> blockDisabled
        else -> blockInactive
    }

    fun dataSize(value: Long?): String =
        if (value == null) unlimited else digits(Formats.bytes(value))

    fun percent(fraction: Float?): String {
        val value = Formats.percent(fraction)
        return if (fa) "${digits(value)}٪" else "$value%"
    }
}

val MagsinFaStrings = MagsinStrings(AppLanguage.FA)
val MagsinEnStrings = MagsinStrings(AppLanguage.EN)

val LocalStrings = staticCompositionLocalOf { MagsinFaStrings }

/** Current-language strings; recomposes when the language changes. */
val strings: MagsinStrings
    @Composable @ReadOnlyComposable get() = LocalStrings.current
