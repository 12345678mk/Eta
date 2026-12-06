package io.github.mangi.eta.agent.expert

/** 当前打开的会话 id，供设置页做"绑定到当前会话"用；由 AgentAppState 维护。 */
internal object CurrentConversation {
    @Volatile
    var id: String? = null
}
