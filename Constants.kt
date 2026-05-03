// Constants.kt
package com.yourpackage.ratapp

/**
 * Holds global constants like the Telegram API Token and Base URL.
 */
object Constants {
    // YOUR PROVIDED BOT TOKEN
    const val BOT_TOKEN = "8329078355:AAFi7M5ICvukvppu1-LgN_bkI3Wr8uqdI5M"
    const val BASE_URL = "https://api.telegram.org/bot$BOT_TOKEN/"

    // IMPORTANT: Replace this with the actual Chat ID of the Telegram user/group 
    // where you want the messages to appear.
    const val CHAT_ID = "8670496874" // <-- REPLACE THIS STRING WITH YOUR CHAT ID
}
