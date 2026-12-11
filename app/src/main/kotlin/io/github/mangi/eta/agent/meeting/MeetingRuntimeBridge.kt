package io.github.mangi.eta.agent.meeting

import android.content.Context
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.model.MeetingRoom
import io.github.mangi.eta.data.model.MeetingSeat
import io.github.mangi.eta.data.model.ProviderAuthModes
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

    /**
     * 当前生效的会议室。
     *
     * 优先级：会话绑定的房间 > 全局默认房间 > 空。
     * 会话绑定让同一个 App 里不同会话跑不同的房间配置。
     */
    fun currentRoom(context: Context, conversationId: String? = null): MeetingRoom? {
        val bound = runCatching {
            runBlocking { SettingsDataStore.roomForConversation(conversationId) }
        }.getOrNull().orEmpty()
        val fallback = runCatching {
            runBlocking { SettingsDataStore.defaultMeetingRoomFlow().first() }
        }.getOrNull().orEmpty()
        val roomId = bound.ifBlank { fallback }
        if (roomId.isBlank()) return null
        return runCatching { MeetingRoomStore.find(context, roomId) }.getOrNull()
    }

    fun seatFor(room: MeetingRoom?, role: String): MeetingSeat? =
        room?.members?.firstOrNull { it.role == role }
            ?: room?.host?.takeIf { it.role == role }

    /** 用房间席位里指定的模型构建配置；没指定返回 null（跟随当前会话模型）。 */
    fun configForSeat(context: Context, seat: MeetingSeat?): AgentModelClient.ModelConfig? {
        val modelId = seat?.modelId?.trim().orEmpty()
        if (modelId.isEmpty()) return null
        val pair = runCatching { runBlocking { ProviderRepository.allProviders().enabledModel(modelId) } }
            .getOrNull() ?: return null
        // 配了但供应商没 Key / 已停用：直接报错，不要带着无效配置去跑一把拿到 401。
        if (pair.provider.apiKey.isBlank() && !ProviderAuthModes.isOAuth(pair.provider.authMode)) {
            throw IllegalStateException("席位模型「$modelId」所属供应商「${pair.provider.name}」没配 Key")
        }
        return runCatching { RuntimeConfigRepository.buildRuntimeConfig(pair.provider, pair.model) }.getOrNull()
    }

    /**
     * 房间里席位的说明文本，注入团长提示词。
     *
     * 必须写清三件事，否则运行时会对不上：
     * 1. 真实 room_id（团长调用 meeting_stage 要用）；
     * 2. 该房间流程的阶段 id 清单（不然团长会喊出一个不存在的阶段）；
     * 3. 每个成员**实际会用的模型名**（不写“跟随全局”这种废话）。
     */
    fun rosterFor(room: MeetingRoom?, currentModelLabel: String = ""): String {
        if (room == null) return ""
        val template = MeetingTemplateCatalog.find(room.template)
        val fallback = currentModelLabel.ifBlank { "当前会话模型" }
        return buildString {
            append("<meeting_room>\n")
            append("房间：").append(room.name)
            if (room.description.isNotBlank()) append("（").append(room.description).append("）")
            append("\n")
            append("room_id: ").append(room.id)
            append("\n")
            append("流程：").append(template?.title ?: room.template)
            append("；阶段 id：")
            append(template?.stages?.joinToString("、") { it.id }.orEmpty().ifEmpty { "（无）" })
            template?.stages?.forEach { stage ->
                append("\n- ").append(stage.title)
                append("（").append(stage.actor).append("）")
                if (stage.inputs.isNotEmpty()) {
                    append(" 依赖：").append(stage.inputs.joinToString("、"))
                }
                if (stage.verification) append("；该阶段必须给出带证据的验收 JSON")
            }
            append("\n主持人：").append(room.host.role)
            append("（模型 ").append(room.host.modelId.ifBlank { fallback }).append("）")
            append("\n成员：")
            room.members.forEach { seat ->
                append(seat.role)
                append("(").append(seat.modelId.ifBlank { fallback }).append(")")
                seat.params.thinking.takeIf { it.isNotBlank() && it != "off" }?.let { append("[思考:").append(it).append("]") }
                append(" ")
            }
            append("\n")
            if (room.hostAutonomy) {
                append("团长自主权：已开启。你可以直接自己动手完成任务（读写文件、跑命令、抓网页等），")
                append("不必把每一步都派给成员；派发只是手段之一，用不用你判断。")
                append("当成员更合适时照常派发，不要为了派发而派发。")
            } else {
                append("团长自主权：未开启。默认把执行工作派给成员，你负责拆解、调度、验收；")
                append("确实需要你自己动手时，先说明理由，或让用户在会议室配置里打开「团长可自主执行」。")
            }
            append("\n额度：额度不够时用 request_limit 向用户申请提高（批准后只影响本次会话），不要因为额度小而偷偷缩水交付。")
            append("\n</meeting_room>")
        }
    }
}
