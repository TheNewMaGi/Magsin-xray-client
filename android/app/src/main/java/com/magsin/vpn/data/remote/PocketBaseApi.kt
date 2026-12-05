package com.magsin.vpn.data.remote

import com.magsin.vpn.data.remote.dto.AuthRequest
import com.magsin.vpn.data.remote.dto.AuthResponse
import com.magsin.vpn.data.remote.dto.ChangePasswordRequest
import com.magsin.vpn.data.remote.dto.AppVersionResponse
import com.magsin.vpn.data.remote.dto.ConfigsResponse
import com.magsin.vpn.data.remote.dto.EventRequest
import com.magsin.vpn.data.remote.dto.InviteResponse
import com.magsin.vpn.data.remote.dto.MeResponse
import com.magsin.vpn.data.remote.dto.OkResponse
import com.magsin.vpn.data.remote.dto.RedeemInviteRequest
import com.magsin.vpn.data.remote.dto.RedeemInviteResponse
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

/**
 * The only backend the app talks to. Panel addresses, admin tokens and raw
 * subscription URLs never reach the client.
 */
interface PocketBaseApi {

    @POST("api/collections/users/auth-with-password")
    suspend fun authWithPassword(@Body body: AuthRequest): AuthResponse

    /** Requires the Authorization header (added by AuthInterceptor). */
    @POST("api/collections/users/auth-refresh")
    suspend fun authRefresh(): AuthResponse

    @GET("api/magsin/me")
    suspend fun me(): MeResponse

    @GET("api/magsin/configs")
    suspend fun configs(): ConfigsResponse

    /** Changes the signed-in user's password (server verifies the old one). */
    @POST("api/magsin/password")
    suspend fun changePassword(@Body body: ChangePasswordRequest): OkResponse

    /** Latest published app build; public, no credentials in the response. */
    @GET("api/magsin/app-version")
    suspend fun appVersion(): AppVersionResponse

    /**
     * One support signal ("connected", protocol). Sent after a successful
     * tunnel; the server keeps one row per user and type, so it stays tiny.
     */
    @POST("api/magsin/event")
    suspend fun postEvent(@Body body: EventRequest): OkResponse

    /** The signed-in user's referral code and how many people used it. */
    @GET("api/magsin/invite")
    suspend fun invite(): InviteResponse

    /** Redeems a friend's code once; the server rewards both sides. */
    @POST("api/magsin/invite/redeem")
    suspend fun redeemInvite(@Body body: RedeemInviteRequest): RedeemInviteResponse
}
