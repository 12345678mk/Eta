package io.github.mangi.eta.ui.screens.meeting

import android.content.Context
import io.github.mangi.eta.data.model.ProviderAuthModes
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.repository.ProviderRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 会议室配置页用的模型选项。
 *
 * 每个选项带上「能不能真用」的判定：
 * - provider 未启用 → 不可用
 * - 没配 Key（且不是 OAuth 模式）→ 不可用
 * - model 被停用 → 不可用
 *
 * 不可用的选项在界面上标灰且不可选，避免用户在房间里配了一个必然 401 的模型。
 */
internal data class MeetingModelOption(
    val modelId: String,
    val label: String,
    val providerName: String,
    val usable: Boolean,
    val unusableReason: String = "",
)

internal object MeetingModelOptions {

    /** 跟随当前会话模型：不指定 modelId，由运行期决定。 */
    const val FOLLOW_CURRENT = "__follow_current__"

    suspend fun load(context: Context): List<MeetingModelOption> = withContext(Dispatchers.IO) {
        val providers = runCatching { ProviderRepository.allProviders() }.getOrDefault(emptyList())
        buildList {
            providers.forEach { provider ->
                provider.models.forEach { model ->
                    if (!model.isEnabled) return@forEach
                    val (usable, reason) = judge(provider, model.id)
                    add(
                        MeetingModelOption(
                            modelId = model.id,
                            label = model.displayName.ifBlank { model.id },
                            providerName = provider.name,
                            usable = usable,
                            unusableReason = reason,
                        ),
                    )
                }
            }
        }
    }

    /** 按 modelId 查模型是否真能用；查不到也当作不可用。 */
    suspend fun judgeModel(context: Context, modelId: String): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val providers = runCatching { ProviderRepository.allProviders() }.getOrDefault(emptyList())
            val pair = providers.enabledModel(modelId)
            if (pair == null) {
                false to "模型不存在或已停用"
            } else {
                judge(pair.provider, modelId)
            }
        }

    private fun judge(provider: ProviderSetting, modelId: String): Pair<Boolean, String> {
        if (!provider.isEnabled) return false to "供应商「${provider.name}」已停用"
        if (provider.apiKey.isBlank() && !isAuthFree(provider)) {
            return false to "供应商「${provider.name}」没配 Key"
        }
        val model = provider.models.firstOrNull { it.id == modelId }
        if (model == null) return false to "模型已不存在"
        if (!model.isEnabled) return false to "模型已停用"
        return true to ""
    }

    /** OAuth 类供应商（ChatGPT / Grok）不需要手填 Key。 */
    private fun isAuthFree(provider: ProviderSetting): Boolean =
        ProviderAuthModes.isOAuth(provider.authMode)
}
