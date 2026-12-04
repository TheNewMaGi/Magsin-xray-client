package com.magsin.vpn.di

import android.content.Context
import androidx.room.Room
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.magsin.vpn.BuildConfig
import com.magsin.vpn.data.local.MagsinDatabase
import com.magsin.vpn.data.local.ServerDao
import com.magsin.vpn.data.local.SubscriptionDao
import com.magsin.vpn.data.local.UsageDao
import com.magsin.vpn.data.remote.PocketBaseApi
import com.magsin.vpn.data.session.AuthInterceptor
import com.magsin.vpn.data.session.TokenStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideGson(): Gson = GsonBuilder().create()

    @Provides
    @Singleton
    fun provideOkHttpClient(tokenStore: TokenStore): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            // Never log bodies: they can contain the auth token.
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        return OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(tokenStore))
            .addInterceptor(logging)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(client: OkHttpClient, gson: Gson): Retrofit =
        Retrofit.Builder()
            .baseUrl(BuildConfig.BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()

    @Provides
    @Singleton
    fun provideApi(retrofit: Retrofit): PocketBaseApi =
        retrofit.create(PocketBaseApi::class.java)

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): MagsinDatabase =
        Room.databaseBuilder(context, MagsinDatabase::class.java, "magsin.db")
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideServerDao(db: MagsinDatabase): ServerDao = db.serverDao()

    @Provides
    fun provideSubscriptionDao(db: MagsinDatabase): SubscriptionDao = db.subscriptionDao()

    @Provides
    fun provideUsageDao(db: MagsinDatabase): UsageDao = db.usageDao()
}
