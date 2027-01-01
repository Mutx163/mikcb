package com.mutx163.qingyu.pages.ai

class AiCapabilityCatalog(private val providers: List<AiToolProvider>) : AiOperationExecutor {
    override fun definitions(context: AiExecutionContext): List<AiToolDefinition> =
        providers.flatMap { it.definitions(context) }.also { definitions ->
            require(definitions.map { it.name }.distinct().size == definitions.size) { "ai_duplicate_tool" }
        }

    override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
        val provider = providers.firstOrNull { provider -> provider.definitions(context).any { it.name == name } }
            ?: return AiOperationResult.Failed("ai_unavailable", "ai_unavailable")
        return provider.execute(name, arguments, context)
    }
}
