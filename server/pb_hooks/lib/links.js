/// <reference path="../../pb_data/types.d.ts" />

/**
 * Parser for proxy share links returned by the subscription endpoint.
 *
 * Supported: vless://, vmess://, trojan://, ss://, ssr://, hysteria2://,
 * tuic://, wireguard://, socks://, http:// (https://).
 *
 * Only the fields the Servers screen renders are extracted: name, protocol,
 * address, port, transport, security and the raw link for the core.
 */

var B64_ALPHABET =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

/**
 * Minimal base64 decoder (URL-safe tolerant). The JSVM has no `atob`, and
 * reaching for Go helpers here would be overkill.
 */
function base64Decode(input) {
    if (!input) return "";
    var str = String(input).replace(/[\r\n\s]/g, "").replace(/-/g, "+").replace(/_/g, "/");
    while (str.length % 4 !== 0) str += "=";

    var output = "";
    var buffer = 0;
    var bits = 0;

    for (var i = 0; i < str.length; i++) {
        var ch = str.charAt(i);
        if (ch === "=") break;
        var idx = B64_ALPHABET.indexOf(ch);
        if (idx === -1) continue;
        buffer = (buffer << 6) | idx;
        bits += 6;
        if (bits >= 8) {
            bits -= 8;
            output += String.fromCharCode((buffer >> bits) & 0xff);
        }
    }
    return output;
}

/** UTF-8 safe percent-decoding (subscription names are often Persian). */
function decodeComponent(value) {
    if (value === null || value === undefined) return "";
    var s = String(value);
    try {
        return decodeURIComponent(s.replace(/\+/g, " "));
    } catch (err) {
        return s;
    }
}

function utf8FromBinary(binary) {
    // Link fragments are percent-encoded UTF-8, so byte-wise decoding plus
    // decodeURIComponent-style escape handling is enough for our purposes.
    var out = "";
    for (var i = 0; i < binary.length; i++) {
        var code = binary.charCodeAt(i);
        if (code < 128) {
            out += String.fromCharCode(code);
        } else {
            out += "%" + code.toString(16).toUpperCase();
        }
    }
    try {
        return decodeURIComponent(out);
    } catch (err) {
        return binary;
    }
}

function parseQuery(query) {
    var result = {};
    if (!query) return result;
    var pairs = query.split("&");
    for (var i = 0; i < pairs.length; i++) {
        var pair = pairs[i];
        if (!pair) continue;
        var eq = pair.indexOf("=");
        if (eq === -1) {
            result[decodeComponent(pair)] = "";
        } else {
            result[decodeComponent(pair.substring(0, eq))] = decodeComponent(
                pair.substring(eq + 1)
            );
        }
    }
    return result;
}

/** Splits "scheme://userinfo@host:port/path?query#fragment" without a URL lib. */
function parseUri(link) {
    var schemeEnd = link.indexOf("://");
    if (schemeEnd === -1) return null;

    var scheme = link.substring(0, schemeEnd).toLowerCase();
    var rest = link.substring(schemeEnd + 3);

    var fragment = "";
    var hashIdx = rest.indexOf("#");
    if (hashIdx !== -1) {
        fragment = rest.substring(hashIdx + 1);
        rest = rest.substring(0, hashIdx);
    }

    var query = "";
    var qIdx = rest.indexOf("?");
    if (qIdx !== -1) {
        query = rest.substring(qIdx + 1);
        rest = rest.substring(0, qIdx);
    }

    var path = "";
    var slashIdx = rest.indexOf("/");
    if (slashIdx !== -1) {
        path = rest.substring(slashIdx + 1);
        rest = rest.substring(0, slashIdx);
    }

    var userinfo = "";
    var atIdx = rest.lastIndexOf("@");
    if (atIdx !== -1) {
        userinfo = rest.substring(0, atIdx);
        rest = rest.substring(atIdx + 1);
    }

    // IPv6 literals: [::1]:443
    var host = rest;
    var port = "";
    if (rest.charAt(0) === "[") {
        var close = rest.indexOf("]");
        if (close !== -1) {
            host = rest.substring(1, close);
            var afterClose = rest.substring(close + 1);
            if (afterClose.charAt(0) === ":") port = afterClose.substring(1);
        }
    } else {
        var colon = rest.lastIndexOf(":");
        if (colon !== -1) {
            host = rest.substring(0, colon);
            port = rest.substring(colon + 1);
        }
    }

    return {
        scheme: scheme,
        userinfo: userinfo,
        host: host,
        port: port,
        path: path,
        query: query,
        fragment: fragment,
        params: parseQuery(query),
    };
}

function transportOf(params) {
    var net = params.type || params.net || params.obfs || "";
    net = String(net).toLowerCase();
    if (net === "ws" || net === "websocket") return "ws";
    if (net === "grpc" || net === "gun") return "grpc";
    if (net === "httpupgrade") return "httpupgrade";
    // xhttp (a.k.a. splithttp) is its own transport for the core; treating it
    // as tcp made the client build an outbound the server could not match.
    if (net === "xhttp" || net === "splithttp") return "xhttp";
    if (net === "h2" || net === "http") return "http";
    if (net === "kcp" || net === "mkcp") return "kcp";
    if (net === "quic") return "quic";
    return "tcp";
}

function securityOf(params) {
    var sec = String(params.security || params.tls || "").toLowerCase();
    if (sec === "reality") return "reality";
    if (sec === "tls" || sec === "xtls" || sec === "1" || sec === "true") return "tls";
    return "none";
}

function buildResult(base) {
    var name = base.name || base.address || "Server";
    return {
        name: name,
        protocol: base.protocol,
        address: base.address || "",
        port: base.port || "",
        transport: base.transport || "tcp",
        security: base.security || "none",
        country_code: base.country_code || "",
        raw_link: base.raw_link,
    };
}

function probeCountry(name) {
    // Panel remark conventions: "🇩🇪 Germany", "DE - Frankfurt", "آلمان · فرانکفورت"
    var n = String(name || "");

    // Size units and other capitalised words that must never be read as a
    // country code (a remark like "... | 80.0 GB" used to yield "GB").
    var NOT_COUNTRIES = {
        GB: true, MB: true, TB: true, KB: true, CDN: true, TLS: true,
        WS: true, TCP: true, UDP: true, GRPC: true, ID: true, IP: true,
        OK: true, NEW: true, OLD: true, VIP: true, US: false,
    };

    var flags = {
        "🇩🇪": "DE", "🇳🇱": "NL", "🇹🇷": "TR", "🇫🇮": "FI", "🇫🇷": "FR",
        "🇬🇧": "GB", "🇺🇸": "US", "🇦🇪": "AE", "🇮🇷": "IR", "🇸🇪": "SE",
        "🇩🇰": "DK", "🇳🇴": "NO", "🇨🇭": "CH", "🇦🇹": "AT", "🇵🇱": "PL",
        "🇷🇺": "RU", "🇯🇵": "JP", "🇸🇬": "SG", "🇮🇳": "IN", "🇨🇦": "CA",
    };
    for (var flag in flags) {
        if (n.indexOf(flag) !== -1) return flags[flag];
    }

    // Only accept a two-letter code at a leading position, optionally inside a
    // bracket prefix, and only when followed by a separator: "DE - Frankfurt",
    // "[NL] Amsterdam". Anything else is too likely to be a unit or a word.
    var match = n.match(/^(?:\[[^\]]{0,12}\]\s*)?([A-Z]{2})\s*(?:[-•·|:]|$)/);
    if (match && !NOT_COUNTRIES[match[1]]) return match[1];

    return "";
}

function parse(link) {
    var raw = String(link || "").trim();
    if (!raw) return null;

    var lower = raw.toLowerCase();

    if (lower.indexOf("vmess://") === 0) return parseVmess(raw);
    if (lower.indexOf("ss://") === 0 && lower.indexOf("ssr://") !== 0) return parseShadowsocks(raw);
    if (lower.indexOf("ssr://") === 0) return parseSsr(raw);

    var uri = parseUri(raw);
    if (!uri) return null;

    var protocol = uri.scheme;
    if (protocol === "https") protocol = "http";

    var known = {
        vless: true,
        trojan: true,
        hysteria2: true,
        hy2: true,
        tuic: true,
        wireguard: true,
        socks: true,
        http: true,
        ss: true,
    };
    if (!known[protocol]) return null;

    var name = decodeComponent(uri.fragment) || uri.host;

    var result = buildResult({
        protocol: protocol === "hy2" ? "hysteria2" : protocol,
        name: name,
        address: uri.host,
        port: uri.port,
        transport: transportOf(uri.params),
        security: securityOf(uri.params),
        country_code: probeCountry(name),
        raw_link: raw,
    });

    return result;
}

function parseVmess(raw) {
    var payload = raw.substring("vmess://".length).trim();
    // The base64 payload is UTF-8 JSON (the remark/ps is often Persian), so it
    // must be decoded as UTF-8 rather than byte-for-char.
    var decoded = utf8FromBinary(base64Decode(payload));
    if (!decoded) return null;

    var data;
    try {
        data = JSON.parse(decoded);
    } catch (err) {
        return null;
    }
    if (!data || !data.add) return null;

    var net = String(data.net || "tcp").toLowerCase();
    var transport = "tcp";
    if (net === "ws") transport = "ws";
    else if (net === "grpc") transport = "grpc";
    else if (net === "h2" || net === "http") transport = "http";
    else if (net === "kcp") transport = "kcp";
    else if (net === "quic") transport = "quic";

    var security = "none";
    var tlsValue = String(data.tls || "").toLowerCase();
    if (tlsValue === "tls" || tlsValue === "reality") security = tlsValue;

    var name = String(data.ps || data.remarks || data.add);

    return buildResult({
        protocol: "vmess",
        name: name,
        address: String(data.add),
        port: String(data.port || ""),
        transport: transport,
        security: security,
        country_code: probeCountry(name),
        raw_link: raw,
    });
}

function parseShadowsocks(raw) {
    var uri = parseUri(raw);
    if (!uri) return null;

    var security = "none";
    var method = uri.params.method || "";
    if (method === "2022-blake3-aes-128-gcm" || method === "2022-blake3-aes-256-gcm") {
        security = "2022";
    }

    var name = decodeComponent(uri.fragment) || uri.host;
    return buildResult({
        protocol: "ss",
        name: name,
        address: uri.host,
        port: uri.port,
        transport: "tcp",
        security: security,
        country_code: probeCountry(name),
        raw_link: raw,
    });
}

function parseSsr(raw) {
    var decoded = utf8FromBinary(base64Decode(raw.substring("ssr://".length)));
    if (!decoded) return null;
    var parts = decoded.split(":");
    if (parts.length < 2) return null;
    return buildResult({
        protocol: "ssr",
        name: "SSR " + parts[0],
        address: parts[0],
        port: parts[1],
        transport: "tcp",
        security: "none",
        country_code: probeCountry(parts[0]),
        raw_link: raw,
    });
}

/**
 * Panels sometimes insert an account-info entry into the subscription: a valid
 * share link whose remark is the username plus the remaining quota. It is not
 * a server, so it must never reach the app's server list.
 *
 * Remarks are configurable and may contain the username or a traffic amount
 * for real servers too ("user_1042 | Germany"), so matching those tokens alone
 * hides real configs. Instead, strip all account-metadata tokens: if a
 * meaningful word is left, the entry is a real server.
 */
var TRAFFIC_AMOUNT = /[0-9۰-۹٠-٩]+(?:[.,][0-9۰-۹٠-٩]+)?\s*(?:GB|MB|TB|KB|گیگ|مگ|ترابایت)/i;
var DAYS = /[0-9۰-۹٠-٩]+\s*(?:days?|روز)/i;
var INFO_WORD = /(remaining|left|expire[sd]?|traffic|usage|days?|باقی|مانده|حجم|انقضا|ترافیک|مصرف|روز)/i;
var LABEL_WORD = /(magsin|vpn|config|account|plan|حساب|کانفیگ|اشتراک|اکانت|پلن)/i;
var DIGITS = /[0-9۰-۹٠-٩]/;
var LETTER = /[A-Za-z\u00C0-\u024F\u0370-\u052F\u0590-\u05FF\u0600-\u06FF\u0750-\u077F\u0900-\u0DFF\u0E00-\u0EFF\u0F00-\u0FFF\u1000-\u109F\u10A0-\u10FF\u1100-\u11FF\u1E00-\u1FFF\u2C00-\u2DFF\u3040-\u30FF\u3400-\u4DBF\u4E00-\u9FFF\uAC00-\uD7AF\uF900-\uFAFF]/;

function stripAll(text, re) {
    return text.replace(new RegExp(re.source, "gi"), " ");
}

/** Removes every occurrence of a literal string, case-insensitively. */
function stripLiteral(text, needle) {
    if (!needle) return text;
    var lower = text.toLowerCase();
    var target = needle.toLowerCase();
    var out = "";
    var from = 0;
    while (true) {
        var at = lower.indexOf(target, from);
        if (at === -1) {
            out += text.substring(from);
            break;
        }
        out += text.substring(from, at) + " ";
        from = at + target.length;
    }
    return out;
}

/** Emoji only a generated account card uses, never a server remark. */
var ACCOUNT_EMOJI = ["👤", "🔋", "🪫", "⏳", "📅", "🔑", "📶"];

function hasAccountEmoji(name) {
    for (var i = 0; i < ACCOUNT_EMOJI.length; i++) {
        if (name.indexOf(ACCOUNT_EMOJI[i]) !== -1) return true;
    }
    return false;
}

/**
 * Counts the parts a generated account summary is made of, e.g.
 * "👤 test1234 | 🔋 30.0 GB / 30.0 GB | Status: ✅" -> 3.
 */
function accountMarkerCount(name) {
    var count = 0;
    if (hasAccountEmoji(name)) count++;
    if (name.indexOf("∞") !== -1) count++;
    // Status and quota are separate markers: a card has both.
    if (/(status|account|user)\s*[:：]/i.test(name)) count++;
    if (/(quota|traffic|remaining|expire)\s*[:：]/i.test(name)) count++;
    if (/(وضعیت|حساب|کاربر)\s*[:：]/.test(name)) count++;
    if (/(حجم|ترافیک|مانده|باقی)\s*[:：]/.test(name)) count++;
    return count;
}

function isInfoEntry(config, username) {
    if (!config) return false;
    var name = String(config.name || "").trim();
    if (!name) return false;

    // Some panels prepend a generated account card as the first share link:
    // "👤 test1234 | 🔋 30.0 GB / 30.0 GB | Status: ✅". It is a valid link
    // but not a server, and the name on it is the *panel* user, which is not
    // the app account - so matching the username alone never caught it.
    if (accountMarkerCount(name) >= 2) return true;
    if (hasAccountEmoji(name) && TRAFFIC_AMOUNT.test(name)) return true;

    var user = String(username || "").trim();
    var residual = stripLiteral(name, user);
    residual = stripAll(residual, TRAFFIC_AMOUNT);
    residual = stripAll(residual, DAYS);
    residual = stripAll(residual, INFO_WORD);
    residual = stripAll(residual, LABEL_WORD);

    // A real server remark ("Germany", "آلمان · فرانکفورت") still has a
    // meaningful word after the account tokens are removed.
    if (LETTER.test(residual)) return false;

    // Only account metadata is left. Require an actual account signal, so a
    // bare username, an empty remark or a flag-plus-index name ("🇩🇪 12")
    // never hides anything.
    var mentionsUser = !!user && name.toLowerCase().indexOf(user.toLowerCase()) !== -1;
    return (
        TRAFFIC_AMOUNT.test(name) ||
        DAYS.test(name) ||
        INFO_WORD.test(name) ||
        (mentionsUser && DIGITS.test(name))
    );
}

module.exports = {
    parse: parse,
    base64Decode: base64Decode,
    utf8FromBinary: utf8FromBinary,
    isInfoEntry: isInfoEntry,
};
