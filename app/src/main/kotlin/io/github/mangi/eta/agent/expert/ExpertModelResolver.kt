package io.github.mangi.eta.agent.expert

import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.data.model.enabledModel

/**
 * 成员模型解析：用户覆盖 > 档位默认 > 空（继承团长）。
 *
 * 只做"用户配置的解析"，不做自动挑模型；配置了但不可用时抛错，由调用方明确报错。
 */
internal object ExpertModelResolver {

    fun defaultTierFor(expertId: String): String = when (expertId) {
        "analyst", "reviewer" -> "fast"
        "builder" -> "strong"
        else -> "standard"
    }

    /** 返回应使用的 modelId；空串表示继承团长。 */
    suspend fun resolveModelId(expertId: String): String {
        val override = SettingsDataStore.expertModelOverride(expertId)
        if (override.isNotBlank()) return override
        val tiers = SettingsDataStore.modelTiers()
        return tiers[defaultTierFor(expertId)].orEmpty()
    }

    /** 构建该成员的独立配置；modelId 为空返回 null（继承）。不可用则抛异常。 */
    suspend fun configFor(expertId: String): AgentModelClient.ModelConfig? {
        val modelId = resolveModelId(expertId)
        if (modelId.isBlank()) return null
        val pair = ProviderRepository.allProviders().enabledModel(modelId)
            ?: throw IllegalStateException("专家 $expertId 指定的模型不可用：$modelId")
        return RuntimeConfigRepository.buildRuntimeConfig(pair.provider, pair.model)
    }
}
