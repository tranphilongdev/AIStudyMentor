package com.aistudementor.mentor

import android.content.Context
import com.aistudementor.R

/** Render server error codes in the selected app language, regardless of server language. */
object ChatErrors {
    fun message(context:Context,code:String):String=AppLanguage.getString(context,when(code){
        "UNAUTHENTICATED"->R.string.text_your_session_has_expired_please_sign_in_again
        "PROFILE_UNAVAILABLE","PROFILE_REQUIRED"->R.string.chat_error_profile
        "AI_BUDGET_EXHAUSTED"->R.string.chat_error_budget
        "AI_RATE_LIMIT","TOO_MANY_REQUESTS"->R.string.chat_error_rate
        "AI_KEY_INVALID"->R.string.chat_error_key
        "AI_MODEL_UNAVAILABLE"->R.string.chat_error_model
        "AI_TIMEOUT"->R.string.chat_error_timeout
        "AI_INPUT_REJECTED","INVALID_MESSAGE","INVALID_JSON","INVALID_TYPE"->R.string.chat_error_input
        "AI_CONTENT_BLOCKED"->R.string.chat_error_content
        "EMPTY_RESPONSE"->R.string.chat_error_empty
        "AI_CONNECTION_ERROR"->R.string.chat_error_connection
        "TOO_LARGE"->R.string.chat_error_size
        "REQUEST_CONFLICT"->R.string.chat_error_conflict
        "SERVER_BUSY"->R.string.chat_error_busy
        "NOT_FOUND"->R.string.chat_error_endpoint
        else->R.string.text_the_ai_server_is_not_ready
    })
}
