package io.github.mangi.eta.agent.tool

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 模型声明的任务清单（内存级，按会话最近一次运行保留）。 */
internal object AgentTaskListStore {

    data class Item(val title: String, val status: String)

    data class State(val items: List<Item> = emptyList(), val updatedAt: Long = 0L) {
        val done: Int get() = items.count { it.status == "done" }
        val current: String
            get() = items.firstOrNull { it.status == "doing" }?.title
                ?: items.firstOrNull { it.status == "todo" }?.title
                ?: ""
    }

    var state by mutableStateOf(State())
        private set

    fun update(items: List<Item>) {
        state = State(items = items.take(12), updatedAt = System.currentTimeMillis())
    }

    fun reset() {
        state = State()
    }
}
