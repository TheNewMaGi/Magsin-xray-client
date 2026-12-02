package com.magsin.vpn.data.remote

import com.google.gson.Gson
import com.magsin.vpn.data.remote.dto.ApiErrorResponse
import com.magsin.vpn.domain.model.MagsinError
import retrofit2.HttpException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Translates transport/HTTP failures into [MagsinError]s with Persian copy.
 *
 * The backend already sends `{ "error": "<code>", "message": "<fa copy>" }`,
 * so those are preferred; everything else gets a sensible fallback.
 */
object ApiErrors {

    private val gson = Gson()

    fun map(throwable: Throwable): MagsinError {
        if (throwable is MagsinError) return throwable

        if (throwable is HttpException) {
            return fromHttp(throwable)
        }

        if (throwable is UnknownHostException ||
            throwable is SocketTimeoutException ||
            throwable is InterruptedIOException
        ) {
            return MagsinError.network()
        }

        if (throwable is IOException) {
            return MagsinError.network()
        }

        return MagsinError.unknown()
    }

    private fun fromHttp(exception: HttpException): MagsinError {
        val status = exception.code()
        val body = runCatching { exception.response()?.errorBody()?.string() }.getOrNull()

        val parsed = body?.let { raw ->
            runCatching { gson.fromJson(raw, ApiErrorResponse::class.java) }.getOrNull()
        }

        // PocketBase's own error envelope is `{ status, message }`.
        val backendCode = parsed?.error

        if (status == 401) {
            return MagsinError(
                backendCode ?: MagsinError.CODE_UNAUTHORIZED,
                parsed?.message ?: "نشست شما منقضی شده است. دوباره وارد شوید.",
                status,
            )
        }

        if (status == 429) {
            return MagsinError(
                MagsinError.CODE_RATE_LIMITED,
                "تلاش‌های بیش از حد. چند دقیقه صبر کنید و دوباره وارد شوید.",
                status,
            )
        }

        if (backendCode != null) {
            return MagsinError(
                backendCode,
                parsed?.message ?: "درخواست انجام نشد.",
                status,
            )
        }

        // Login failures: PocketBase replies 400 for a bad identity/password.
        if (status == 400) {
            return MagsinError(
                MagsinError.CODE_INVALID_CREDENTIALS,
                "نام کاربری یا رمز عبور اشتباه است.",
                status,
            )
        }

        return MagsinError(
            MagsinError.CODE_UNKNOWN,
            "خطا در ارتباط با سرور (کد $status).",
            status,
        )
    }
}
