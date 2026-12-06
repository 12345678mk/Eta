package io.github.mangi.eta.data.model

import kotlinx.serialization.Serializable

/** 选项交互：模型拿不准时弹选项征求用户选择。 */
/** 超时后的处理策略。 */
@Serializable
internal enum class UserChoiceTimeoutPolicy {
    /** 让模型自行决定（返回 TIMEOUT，模型继续）。 */
    MODEL_DECIDES,
    /** 采用第一个选项。 */
    DEFAULT_OPTION,
    /** 继续等待（把超时翻倍一次）。 */
    WAIT,
}

@Serializable
internal data class UserChoiceSettings(
    val enabled: Boolean = true,
    val timeoutSeconds: Int = 120,
    val timeoutPolicy: UserChoiceTimeoutPolicy = UserChoiceTimeoutPolicy.MODEL_DECIDES,
)
