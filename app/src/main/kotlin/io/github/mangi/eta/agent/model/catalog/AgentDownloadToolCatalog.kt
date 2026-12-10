package io.github.mangi.eta.agent.model.catalog

import org.json.JSONArray
import org.json.JSONObject

/**
 * `download` 工具的 Schema。
 *
 * 与旧的「让模型自己拼 curl」不同：下载走内置源库与镜像竞速，
 * 只允许落在源库白名单域名上，大小上限可在「限制」页调整。
 */
internal object AgentDownloadToolCatalog {
    const val TOOL_NAME = "download"

    fun appendTo(tools: JSONArray) {
        tools.put(schema())
    }

    fun schema(): JSONObject = AgentToolSchema.function(
        name = TOOL_NAME,
        description = "从内置下载源库下载文件到工作区 downloads 目录。" +
            "GitHub 等地址会自动尝试加速镜像并竞速，只允许下载源库白名单内的域名。" +
            "下载完成后返回真实路径、字节数与 sha256；大文件请配合 terminal_job 的后台习惯，" +
            "本工具本身是同步的。",
        parameters = JSONObject()
            .put("type", "object")
            .put("properties", JSONObject()
                .put(
                    "url",
                    JSONObject()
                        .put("type", "string")
                        .put("minLength", 1)
                        .put("maxLength", 2_000)
                        .put("description", "要下载的 http/https 地址。"),
                )
                .put(
                    "dest",
                    JSONObject()
                        .put("type", "string")
                        .put("maxLength", 120)
                        .put("description", "保存的文件名（不含路径）；留空则用 URL 推断。"),
                )
                .put(
                    "sha256",
                    JSONObject()
                        .put("type", "string")
                        .put("maxLength", 64)
                        .put("description", "可选的 sha256 校验值（64 位十六进制）；不匹配则删除已下载文件并报错。"),
                )
                .put(
                    "max_bytes",
                    JSONObject()
                        .put("type", "integer")
                        .put("min", 1)
                        .put("max", 2_000_000_000)
                        .put("description", "本次下载的体积上限（字节）；留空使用「限制」页里的全局上限。"),
                ))
            .put("required", JSONArray().put("url"))
            .put("additionalProperties", false),
    )
}
