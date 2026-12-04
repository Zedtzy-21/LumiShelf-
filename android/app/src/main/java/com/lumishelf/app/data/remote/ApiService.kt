package com.lumishelf.app.data.remote

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.*

interface LumiShelfApi {
 @GET("api/books")
 suspend fun books(
  @Query("limit") limit: Int = 100,
  @Query("offset") offset: Int = 0,
  @Query("q") query: String? = null,
  @Query("category") category: String? = null
 ): Response<List<BookDto>>

 @GET("api/categories")
 suspend fun categories(): Response<List<CategoryDto>>

 data class StatsResponseDto(val books: Int? = null)

 @GET("api/stats")
 suspend fun stats(): Response<StatsResponseDto>

 @GET("api/user/quota")
 suspend fun quota(): Response<QuotaDto>

 @POST("api/books/{id}/download")
 suspend fun download(@Path("id") id: String): Response<DownloadResponseDto>

 @GET("api/favorites")
 suspend fun favorites(): Response<List<BookDto>>

 @POST("api/favorites/{bookId}")
 suspend fun addFavorite(@Path("bookId") id: String): Response<FavoriteResponseDto>

 @DELETE("api/favorites/{bookId}")
 suspend fun removeFavorite(@Path("bookId") id: String): Response<FavoriteResponseDto>

 @POST("api/ai/chat")
 suspend fun chat(@Body body: AiChatRequest): Response<AiChatResponse>

 @GET("api/books/{id}/read")
 suspend fun read(@Path("id") id: String): Response<ReadDto>
}

interface SupabaseAuthApi {
 @Headers("Content-Type: application/json")
 @POST("auth/v1/signup")
 suspend fun signup(
  @Header("apikey") apiKey: String,
  @Body body: SupabaseAuthRequest
 ): Response<SupabaseAuthResponse>

 @Headers("Content-Type: application/json")
 @POST("auth/v1/token")
 suspend fun login(
  @Header("apikey") apiKey: String,
  @Query("grant_type") grantType: String = "password",
  @Body body: SupabaseAuthRequest
 ): Response<SupabaseAuthResponse>

 @Headers("Content-Type: application/json")
 @POST("auth/v1/recover")
 suspend fun recoverPassword(
  @Header("apikey") apiKey: String,
  @Body body: SupabaseRecoveryRequest
 ): Response<ResponseBody>

 @POST("auth/v1/logout")
 suspend fun logout(
  @Header("apikey") apiKey: String,
  @Header("Authorization") authorization: String
 ): Response<Unit>
}