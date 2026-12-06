package io.github.mangi.eta.data.model

import kotlinx.serialization.Serializable

/** 选项交互：模型拿不准时弹选项征求用户选择。 */
@Serializable
internal data class UserChoiceSettings(
    val enabled: Boolean = true,
    val timeoutSeconds: Int = 120,
)
