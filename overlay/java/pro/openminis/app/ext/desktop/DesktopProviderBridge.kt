package pro.openminis.app.ext.desktop

import pro.openminis.app.data.model.LLMModel
import pro.openminis.app.data.model.ModelEntry
import pro.openminis.app.data.model.ProviderCredential
import pro.openminis.app.data.model.ProviderInstance
import pro.openminis.app.data.model.ProviderType
import pro.openminis.app.data.repository.ProviderRepository

/**
 * 把一台电脑注册成"普通 OpenAI 供应商"。
 *
 * 这是整个手机端接入的关键：注册完成后，上游的模型选择器、流式渲染、
 * 思考折叠、用量统计全部自动复用，聊天链路一行都不用改。
 */
object DesktopProviderBridge {

    fun providerIdOf(hostId: String): String = "desktop_$hostId"

    /**
     * 注册或刷新。
     *
     * 先删再加，避免重复注册时留下上一轮的旧模型（电脑卸载了某个模型、
     * 或换了端口，旧条目会一直挂在选择器里）。
     */
    fun attach(repo: ProviderRepository, host: DesktopHost, models: List<RemoteModel>): Int {
        val pid = providerIdOf(host.id)

        runCatching { repo.removeInstance(pid) }
        runCatching { repo.deleteApiKey(pid) }

        val instance = ProviderInstance(
            id = pid,
            label = host.name,
            providerType = ProviderType.openAI,
            credentialType = ProviderCredential.apiKey,
            customBaseURL = DesktopClient.openAiBase(host),
            // baseUrl 已经带了 /v1，再拼一次就变成 /v1/v1/chat/completions
            appendV1Suffix = false,
            isEnabled = true,
        )
        repo.addInstance(instance)
        repo.saveApiKey(pid, host.token)

        // addInstance 对官方 OpenAI 会 seed 一批内置模型；第三方 base 理论上不会，
        // 但这里再清一遍，确保选择器里只有电脑真正报上来的模型。
        runCatching {
            repo.config.value.modelEntries
                .filter { it.providerInstanceId == pid }
                .forEach { repo.removeEntry(it.uuid) }
        }

        models.forEach { m ->
            runCatching {
                repo.addEntry(
                    ModelEntry(
                        providerInstanceId = pid,
                        baseModel = LLMModel(
                            id = m.id,
                            displayName = m.name,
                            provider = host.name,
                            // 电脑端会透传 reasoning_content；不声明的话
                            // 聊天界面会把思考那一行整块隐藏掉
                            supportsReasoning = true,
                        ),
                    )
                )
            }
        }
        return models.size
    }

    fun detach(repo: ProviderRepository, hostId: String) {
        val pid = providerIdOf(hostId)
        runCatching { repo.removeInstance(pid) }
        runCatching { repo.deleteApiKey(pid) }
    }
}
