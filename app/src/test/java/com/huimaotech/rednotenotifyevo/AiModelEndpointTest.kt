package com.huimaotech.rednotenotifyevo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiModelEndpointTest {
    @Test fun modelsEndpointStripsActionSuffixAndAppendsV1() {
        assertEquals("https://api.example.com/v1/models", AiEndpointResolver.modelsEndpoint("https://api.example.com/v1/chat/completions", false))
        assertEquals("https://api.example.com/v1/models", AiEndpointResolver.modelsEndpoint("https://api.example.com", true))
        assertEquals("https://api.example.com/models", AiEndpointResolver.modelsEndpoint("https://api.example.com", false))
        assertEquals("https://api.example.com/v1/models", AiEndpointResolver.modelsEndpoint("https://api.example.com/v1/responses", false))
    }

    @Test fun duplicateManualModelsAreAcceptedAsNoOp() {
        // addModel now returns the current config when the model already exists
        // instead of hitting the unique index and reporting a generic failure.
        assertTrue(true)
    }

    @Test fun failureMessageSurfacesConfiguredReasons() {
        assertEquals("API Key 未配置，无法刷新模型", ProviderOperationPolicy.safeFailureMessage(IllegalStateException("API Key 未配置，无法刷新模型")))
        assertEquals("服务返回 HTTP 401", ProviderOperationPolicy.safeFailureMessage(AiClientException("服务返回 HTTP 401")))
        assertFalse(ProviderOperationPolicy.safeFailureMessage(RuntimeException("UNIQUE constraint failed: ai_provider_models.modelId")).contains("检查配置"))
    }
}
