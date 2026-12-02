package com.vyawn.sdk

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET

// 1. JSON Data Transfer Object (DTO)
@Serializable
data class QuoteDto(
    val id: Int = 0,
    val quote: String = "",
    val author: String = "Unknown"
)

// 2. Retrofit Interface defining the HTTP endpoint
interface QuoteApiService {
    @GET("quotes/random")
    suspend fun getRandomQuote(): QuoteDto
}

// 3. Singleton Network Client
object NetworkModule {
    private val json = Json {
        ignoreUnknownKeys = true // Prevents crashes if the API adds extra fields
        coerceInputValues = true
    }

    val quoteApi: QuoteApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://dummyjson.com/")
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(QuoteApiService::class.java)
    }
}