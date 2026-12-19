package io.candy.tick.data

import java.time.Instant

/** 失败分类（UI 分文案，错误可行动） */
sealed interface SourceError {
    data object NetworkUnreachable : SourceError
    data object Timeout : SourceError
    data object NotFound : SourceError
    data object BranchUnavailable : SourceError
    data object TokenRejected : SourceError
    data class RateLimited(val retryAt: Instant?) : SourceError
    data class Http(val code: Int) : SourceError
    data object StorageFull : SourceError
}

class SourceException(
    val error: SourceError,
    cause: Throwable? = null,
    val detailCode: String? = null,
) : Exception(error.toString(), cause)

val SourceError.isInaccessible: Boolean
    get() = this is SourceError.NotFound || this is SourceError.TokenRejected

val SourceError.errorCode: String
    get() = when (this) {
        SourceError.NetworkUnreachable -> "E-NET"
        SourceError.Timeout -> "E-TIME"
        SourceError.NotFound -> "HTTP 404"
        SourceError.BranchUnavailable -> "E-BRANCH"
        SourceError.TokenRejected -> "HTTP 401"
        is SourceError.RateLimited -> "HTTP 403"
        is SourceError.Http -> "HTTP $code"
        SourceError.StorageFull -> "E-DISK"
    }
