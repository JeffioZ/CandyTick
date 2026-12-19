package io.candy.tick.core.network

/**
 * 面向未来的通用大语言模型调用抽象（支撑 README/发布说明流式翻译，以及后续更新摘要、应用风险解读）。
 */
data class LlmRequest(
    val systemPrompt: String,
    val userPrompt: String,
    val temperature: Double = 0.2,
)

data class LlmResponse(
    val content: String,
    val totalTokens: Long = 0L,
)

interface LlmClient {
    suspend fun complete(request: LlmRequest): Result<LlmResponse>
}
