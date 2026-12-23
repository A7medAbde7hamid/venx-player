package com.venx.player.model

/** INV-3: empty is not failed, and failed is not empty. */
sealed interface VenxResult<out T> {
    data class Ok<T>(val value: T) : VenxResult<T>
    data class Failed(val code: ErrorCode, val detail: String?, val retryable: Boolean) : VenxResult<Nothing>
    data object Empty : VenxResult<Nothing>
}

/**
 * FINAL_ARCHITECTURE.md 8: a closed set, so user-visible text comes from the code.
 *
 * The set is closed on purpose: adding a member breaks every exhaustive match and
 * makes each consumer decide what the new code means instead of letting it fall
 * through. So every consumer handles every member.
 *
 * The Android adapter that maps these to platform constants (P1-C5) owes an entry
 * for each one, and an entry is an answer rather than a case to think about
 * later. `PERMISSION` becomes the platform's permission-denied code.
 * `INVALID_ARGUMENT` is a caller bug, so the adapter answers it where the bug is
 * rather than dressing it as a user-visible failure. `CANCELLED` is the caller's
 * own cancellation, not a fault the platform is told about: the adapter settles
 * it quietly and returns. What it must not do is fall through to a branch that
 * throws, which would turn a caller bug or a cancellation into a crash report
 * months later instead of a failure at the place that caused it.
 */
enum class ErrorCode {
    NETWORK, BUSY, PARSE, PERMISSION, NOT_FOUND, IO, UNSUPPORTED_FORMAT, CANCELLED, INVALID_ARGUMENT
}
