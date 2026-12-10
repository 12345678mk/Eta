package io.github.mangi.eta.agent.meeting

import android.content.Context
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.model.MeetingRoom
import io.github.mangi.eta.data.model.MeetingSeat
import io.github.mangi.eta.data.model.MeetingTemplateCatalog
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * 会议室与运行期的桥：把「房间里配的东西」真正带进派发链路。
 *
 * 优先级：房间里显式配的模型 > 专家档位（fast/standard/strong）。
 */
internal object MeetingRuntimeBridge {

    /** 当前生效的默认会议室（未设置则为空）。 */
    fun currentRoom(context: Context): MeetingRoom? {
        val roomId = runCatching {
            runBlocking { SettingsDataStore.defaultMeetingRoomFlow().first() }
        }.getOrNull().orEmpty()
        if (roomId.isBlank()) return null
        return runCatching { MeetingRoomStore.find(context, roomId) }.getOrNull()
    }

    fun seatFor(room: MeetingRoom?, role: String): MeetingSeat? =
        room?.members?.firstOrNull { it.role == role }
            ?: room?.host?.takeIf { it.role == role }

    /** 用房间席位里指定的模型构建配置；没指定返回 null（交给专家档位兜底）。 */
    fun configForSeat(context: Context, seat: MeetingSeat?): AgentModelClient.ModelConfig? {
        val modelId = seat?.modelId?.trim().orEmpty()
        if (modelId.isEmpty()) return null
        val pair = runCatching { runBlocking { ProviderRepository.allProviders().enabledModel(modelId) } }
            .getOrNull() ?: return null
        return runCatching { RuntimeConfigRepository.buildRuntimeConfig(pair.provider, pair.model) }.getOrNull()
    }

    /** 房间里席位的说明文本，注入团长提示词。 */
    fun rosterFor(room: MeetingRoom?): String {
        if (room == null) return ""
        val template = MeetingTemplateCatalog.find(room.template)
        return buildString {
            append("<meeting_room>\n")
            append("房间：").append(room.name)
            if (room.description.isNotBlank()) append("（").append(room.description).append("）")
            append("\n")
            append("流程：").append(template?.title ?: room.template)
            template?.stages?.forEach { stage ->
                append("\n- ").append(stage.title)
                append("（").append(stage.actor).append("）")
                if (stage.inputs.isNotEmpty()) {
                    append(" 依赖：").append(stage.inputs.joinToString("、"))
                }
                if (stage.verification) append("；该阶段必须给出带证据的验收 JSON")
            }
            append("\n主持人：").append(room.host.role)
            room.host.modelId.takeIf { it.isNotBlank() }?.let { append("（模型 ").append(it).append("）") }
            append("\n成员：")
            room.members.forEach { seat ->
                append(seat.role)
                seat.modelId.takeIf { it.isNotBlank() }?.let { append("(").append(it).append(")") }
                seat.params.thinking.takeIf { it.isNotBlank() && it != "off" }?.let { append("[思考:").append(it).append("]") }
                append(" ")
            }
            append("\n</meeting_room>")
        }
    }
}
