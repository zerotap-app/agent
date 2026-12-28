package com.inscode.zerotap.agent.api

import kotlinx.serialization.Serializable

@Serializable
sealed class ActionResult {
    @Serializable data class Success(val message: String = "OK", val data: String? = null) : ActionResult()
    @Serializable data class Error(val message: String, val code: String = "UNKNOWN") : ActionResult()
}
