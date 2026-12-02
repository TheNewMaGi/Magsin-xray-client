/// <reference path="../../pb_data/types.d.ts" />

/**
 * Shared error type for the Magsin API.
 *
 * Carries an HTTP status plus a stable machine code the Android app branches
 * on, and already-localised Persian copy for the UI.
 */
function MagsinError(status, code, message) {
    this.status = status;
    this.code = code;
    this.message = message;
    if (Error.captureStackTrace) Error.captureStackTrace(this, MagsinError);
}
MagsinError.prototype = Object.create(Error.prototype);
MagsinError.prototype.constructor = MagsinError;
MagsinError.prototype.name = "MagsinError";

module.exports = {
    MagsinError: MagsinError,
    isMagsinError: function (err) {
        return err instanceof MagsinError;
    },
};
