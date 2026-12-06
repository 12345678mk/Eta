package io.github.mangi.eta.agent.tool

/**
 * 单次任务级开关：只影响「下一次 run」，run 开始时被消费并清空。
 * 目前承载选项交互的临时开关；后续新增的 per-run 能力也放这里。
 */
internal object RunFlags {

    /** null = 跟随全局设置；true/false = 本次任务强制开/关。 */
    @Volatile
    var userChoiceOverride: Boolean? = null

    fun consumeUserChoiceOverride(): Boolean? {
        val value = userChoiceOverride
        userChoiceOverride = null
        return value
    }

    /** 最近一次 run 实际生效的选项交互开关（供审计与 UI 显示）。 */
    @Volatile
    var userChoiceEffective: Boolean = true
}
