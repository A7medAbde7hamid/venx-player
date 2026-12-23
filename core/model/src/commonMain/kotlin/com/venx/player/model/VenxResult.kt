package com.venx.player.model

/** INV-3: empty is not failed, and failed is not empty. */
sealed interface VenxResult<out T> {
    data class Ok<T>(val value: T) : VenxResult<T>
    data class Failed(val code: ErrorCode, val detail: String?, val retryable: Boolean) : VenxResult<Nothing>
    data object Empty : VenxResult<Nothing>
}

/** FINAL_ARCHITECTURE.md 8: a closed set, so user-visible text comes from the code. */
enum class ErrorCode {
    NETWORK, BUSY, PARSE, PERMISSION, NOT_FOUND, IO, UNSUPPORTED_FORMAT, CANCELLED
}
