// TelegramApi.kt
package com.yourpackage.ratapp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.http.*
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File

// --- Data Models ---
data class TelegramUpdate(
    val update_id: Long,
    val message: Message?
)
data class Message(
    val message_id: Long,
    val chat: Chat,
    val text: String?
)
data class Chat(
    val id: Long
)

data class SendMessageRequest(
    @Field("chat_id") val chatId: Long,
    @Field("text") val text: String,
    @Field("parse_mode") val parseMode: String = "Markdown"
)

data class SendMessageResponse(
    val ok: Boolean,
    val result: SendMessageResult
)

data class SendMessageResult(
    val message_id: Long
)

// --- API Interface ---
interface TelegramApi {
    @GET("getUpdates")
    suspend fun getUpdates(): List<TelegramUpdate>

    @POST("sendMessage")
    suspend fun sendMessage(@Body message: SendMessageRequest): SendMessageResponse
    
    // Note: While sendPhoto and sendVideo are better, we reuse the interface 
    // and let the main logic handle the file URL construction.
}

// --- Retrofit Singleton ---
object ApiClient {
    private val retrofit = Retrofit.Builder()
        .baseUrl(Constants.BASE_URL)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val telegramApi: TelegramApi = retrofit.create(TelegramApi::class.java)
}
