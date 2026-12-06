/**
 * Magsin website settings.
 *
 * Edit this file to publish your own values; the pages pick them up on load.
 * An empty string means "keep what the HTML shows", and apkUrl is overridden
 * automatically by /api/magsin/app-version (MAGSIN_APP_APK_URL on the server).
 */
window.MAGSIN_SITE = {
  // Fallbacks only; the live APK URL, version and notes come from the API.
  apkUrl: "",
  version: "",
  size: "۱۲ مگابایت",
  minAndroid: "۸",

  telegram: "@magsin_support",
  telegramUrl: "", // e.g. https://t.me/magsin_support
  email: "support@magsin.app",
  hours: "هر روز، ۹ تا ۲۳",

  // Plans shown on /pricing.html. Set price to what the seller charges.
  plans: [
    { id: "base", price: "۲۵۰ هزار تومان", gb: "۳۰", days: "۳۰" },
    { id: "standard", price: "۴۵۰ هزار تومان", gb: "۶۰", days: "۶۰" },
    { id: "pro", price: "۸۰۰ هزار تومان", gb: "۱۲۰", days: "۹۰" }
  ]
};
