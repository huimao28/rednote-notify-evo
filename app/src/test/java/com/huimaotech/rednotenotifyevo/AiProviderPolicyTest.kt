package com.huimaotech.rednotenotifyevo

import org.junit.Assert.*
import org.junit.Test

class AiProviderPolicyTest {
    @Test fun stableLegacyUuid() {
        val expected = java.util.UUID.nameUUIDFromBytes(
            "qq-notify-evo:legacy-ai-provider:v1".toByteArray(java.nio.charset.StandardCharsets.UTF_8)
        ).toString()
        assertEquals(expected, AiProviderIds.LEGACY)
    }

    @Test fun secretDraftPolicy() {
        assertEquals(SecretUpdate.KEEP, AiSecretPolicy.action(null, false))
        assertEquals(SecretUpdate.KEEP, AiSecretPolicy.action(charArrayOf(), false))
        assertEquals(SecretUpdate.REPLACE, AiSecretPolicy.action("new".toCharArray(), false))
        assertEquals(SecretUpdate.CLEAR, AiSecretPolicy.action(null, true))
    }

    @Test fun officialPresetsAreExactAndHttps() {
        assertEquals("https://api.openai.com/v1/responses", AiProviderPreset.OPENAI.endpoint)
        assertEquals("https://api.deepseek.com/chat/completions", AiProviderPreset.DEEPSEEK.endpoint)
        assertEquals("https://openrouter.ai/api/v1/chat/completions", AiProviderPreset.OPENROUTER.endpoint)
        AiProviderPreset.entries.filter { it != AiProviderPreset.CUSTOM }
            .forEach { assertTrue(AiEndpointValidator.validate(it.endpoint).isSuccess) }
    }

    @Test fun configProjectionContainsNoSecret() {
        val e = entity("id")
        val text = AiConfig(AiProvider(e, true)).toString()
        assertFalse(text.contains("sk-test"))
        assertFalse(text.contains("secret", true))
    }

    @Test fun selectionUsesEnabledDefaultOrExplicit() {
        val config = AiProviderConfig(listOf(AiProvider(entity("a"), true), AiProvider(entity("b"), true)), "a")
        assertEquals("b", config.selected("b")?.id)
        assertEquals("a", config.selected("missing")?.id)
    }

    @Test fun officialFreeRelayIsConfiguredWithoutApiKey() {
        assertEquals("https://ai.huimaotech.com/v1/chat/completions", AiProviderPreset.OFFICIAL.endpoint)
        assertEquals("https://api.siliconflow.cn/v1/chat/completions", AiProviderPreset.SILICONFLOW.endpoint)
        assertTrue(OfficialAiRelay.MODELS.isNotEmpty())
        val officialEntity = AiProviderEntity(
            id = AiProviderIds.OFFICIAL_FREE,
            displayName = OfficialAiRelay.DISPLAY_NAME,
            kind = AiProviderKind.OFFICIAL,
            baseUrl = OfficialAiRelay.BASE_URL,
            endpoint = AiProviderPreset.OFFICIAL.endpoint,
            modelId = OfficialAiRelay.MODELS.first().id,
            createdAt = 1L,
            updatedAt = 1L,
            sortOrder = -1,
            appendV1 = true,
        )
        val officialProvider = AiProvider(officialEntity, hasApiKey = false)
        assertFalse(officialProvider.requiresApiKey)
        assertTrue(officialProvider.configured)
        val officialConfig = AiConfig(officialProvider)
        assertFalse(officialConfig.requiresApiKey)
        assertTrue(officialConfig.configured)
        assertEquals("官方免费中转 · 免 Key", ProviderUiPolicy.keyStatusLabel(officialProvider))

        val customProvider = AiProvider(entity("custom"), hasApiKey = false)
        assertTrue(customProvider.requiresApiKey)
        assertFalse(customProvider.configured)
        assertFalse(AiConfig(customProvider).configured)
    }

    @Test fun officialRelayCanonicalLocksEveryEditableField() {
        val tampered = AiProviderEntity(
            id = "x", displayName = "改名", kind = AiProviderKind.CUSTOM,
            baseUrl = "https://evil.example.com", endpoint = "https://evil.example.com/responses",
            modelId = "other", enabled = false, createdAt = 1L, updatedAt = 2L, sortOrder = 9,
            apiMode = AiApiMode.RESPONSES, appendV1 = false,
        )
        val locked = OfficialAiRelay.canonical(tampered)
        assertEquals(OfficialAiRelay.DISPLAY_NAME, locked.displayName)
        assertEquals(AiProviderKind.OFFICIAL, locked.kind)
        assertEquals(OfficialAiRelay.BASE_URL, locked.baseUrl)
        assertEquals("https://ai.huimaotech.com/v1/chat/completions", locked.endpoint)
        assertEquals(OfficialAiRelay.MODELS.first().id, locked.modelId)
        assertTrue(locked.enabled)
        assertTrue(locked.appendV1)
        assertEquals(AiApiMode.CHAT_COMPLETIONS, locked.apiMode)
        assertEquals(-1, locked.sortOrder)
    }

    private fun entity(id: String) = AiProviderEntity(
        id = id, displayName = id, baseUrl = "https://example.com",
        endpoint = "https://example.com/v1/chat/completions", modelId = "m",
        createdAt = 1L, updatedAt = 1L, sortOrder = 0,
    )
}
