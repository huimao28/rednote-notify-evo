package com.huimaotech.rednotenotifyevo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

object ProviderUiPolicy {
    fun preset(kind: AiProviderKind) = AiProviderPreset.entries.first { it.name == kind.name }
    fun keyStatusLabel(provider: AiProvider): String = when {
        !provider.requiresApiKey -> "官方免费中转 · 免 Key"
        provider.hasApiKey -> "Key 已配置"
        else -> "Key 未配置"
    }
    fun summary(provider: AiProvider?) = provider?.let { "${it.displayName} · ${it.endpointHost ?: "端点无效"} · ${keyStatusLabel(it)}" } ?: "尚未配置默认 Provider"
}

@Composable fun ProviderSettingsSummary(state: AiUiState, onManage: () -> Unit) {
    val provider = state.providers.firstOrNull { it.id == state.config.providerId }
    val configured = provider?.configured == true
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = settingsCardContainer(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(42.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        Text(
                            text = provider?.displayName ?: "AI Provider",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        modifier = Modifier.padding(start = 12.dp),
                        color = if (configured) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Text(
                            text = if (configured) "已就绪" else "待配置",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (configured) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                Text(
                    text = ProviderUiPolicy.summary(provider),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onManage,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("AI 接口配置")
                }
            }
        }
        SettingsFootnote("内置官方免费中转（仅开放硅基流动免费模型，免配 Key 开箱即用）；自备 API Key 仅使用本机密钥库加密存储。")
    }
}

data class AiInterfaceActions(val save: (AiProviderEntity, CharArray) -> Unit, val setDefaultProvider: (String) -> Unit = {})

private val ByokPresetKinds = listOf(
    AiProviderKind.DEEPSEEK, AiProviderKind.SILICONFLOW, AiProviderKind.ZHIPU,
    AiProviderKind.DOUBAO, AiProviderKind.OPENAI, AiProviderKind.CUSTOM,
)

private fun byokHint(kind: AiProviderKind): String = when (kind) {
    AiProviderKind.DEEPSEEK -> "也支持 deepseek-reasoner（深度思考）"
    AiProviderKind.SILICONFLOW -> "新用户有免费额度，支持 Qwen / DeepSeek 等模型"
    AiProviderKind.ZHIPU -> "glm-4-flash 免费可用"
    AiProviderKind.DOUBAO -> "Model 填火山方舟推理接入点 ID"
    AiProviderKind.OPENAI -> "标准 OpenAI 接口"
    else -> "任意兼容 /chat/completions 的中转或本地服务"
}

private fun displayBaseUrl(provider: AiProvider?, preset: AiProviderPreset): String {
    val raw = provider?.entity?.baseUrl?.takeIf { it.isNotBlank() } ?: preset.baseUrl
    if (raw.isBlank()) return raw
    val append = provider?.entity?.appendV1 ?: preset.appendV1
    return when {
        raw.endsWith("/v1") || raw.endsWith("/v3") || raw.endsWith("/v4") -> raw
        append || preset == AiProviderPreset.DEEPSEEK -> "$raw/v1"
        else -> raw
    }
}

private fun appendV1For(baseUrl: String): Boolean {
    val raw = baseUrl.trim().trimEnd('/')
    return !(raw.endsWith("/v1") || raw.endsWith("/v3") || raw.endsWith("/v4"))
}

private fun uniqueProviderName(base: String, existing: List<AiProvider>): String {
    val names = existing.map { it.displayName }.toSet()
    if (base !in names) return base
    var index = 2
    while ("$base $index" in names) index++
    return "$base $index"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ProviderListScreen(state: AiUiState, onBack: () -> Unit, onAdd: () -> Unit, onEdit: (String) -> Unit, onSetDefaultProvider: (String) -> Unit) {
    Scaffold(containerColor = Color.Transparent, topBar = { TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent), title = { Text("AI 接口配置") }, navigationIcon = { Back(onBack) }) }) { p ->
        LazyColumn(
            Modifier.fillMaxSize().padding(p),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(
                    "点左侧设置，点右侧设默认；模型在主界面选择。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Provider 列表", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                    TextButton(onClick = onAdd) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("新增 Provider")
                    }
                }
            }
            state.providerOperationMessage?.let { message ->
                item {
                    Text(message, color = if (state.providerOperationError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
            }
            if (state.providers.isEmpty()) {
                item { Card { Text("尚无 Provider。点「新增 Provider」添加自备 Key。", Modifier.padding(20.dp)) } }
            }
            items(state.providers.sortedBy { it.entity.kind != AiProviderKind.OFFICIAL }, key = { it.id }) { provider ->
                val isDefault = provider.id == state.config.providerId
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                        // Left: open this Provider's settings.
                        Column(
                            Modifier.weight(1f).clickable { onEdit(provider.id) }
                                .semantics { role = Role.Button }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(provider.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(provider.endpointHost ?: "端点无效", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${ProviderUiPolicy.keyStatusLabel(provider)} · ${provider.models.size} 个模型", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        VerticalDivider(Modifier.fillMaxHeight().padding(vertical = 12.dp))
                        // Right: choose as default Provider.
                        Column(
                            Modifier.width(76.dp).fillMaxHeight()
                                .clickable(enabled = !isDefault && !state.providerOperationRunning) { onSetDefaultProvider(provider.id) }
                                .semantics { role = Role.Button }
                                .padding(vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                if (isDefault) Icons.Default.CheckCircle else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = if (isDefault) "默认 Provider" else "设为默认 Provider",
                                tint = if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                if (isDefault) "默认" else "设默认",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item {
                Text(
                    "仅发送所选会话预览，不附带密码与凭证。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun PresetChips(selected: AiProviderKind, onSelect: (AiProviderKind) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("快捷平台预设", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ByokPresetKinds.forEach { kind ->
                FilterChip(
                    selected = selected == kind,
                    onClick = { onSelect(kind) },
                    label = { Text(ProviderUiPolicy.preset(kind).label) },
                )
            }
        }
        Text(byokHint(selected), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun ApiModeChips(mode: AiApiMode, enabled: Boolean = true, onChange: (AiApiMode) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("API 模式", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(mode == AiApiMode.CHAT_COMPLETIONS, { onChange(AiApiMode.CHAT_COMPLETIONS) }, { Text("Chat API") }, enabled = enabled)
            FilterChip(mode == AiApiMode.RESPONSES, { onChange(AiApiMode.RESPONSES) }, { Text("Responses API") }, enabled = enabled)
        }
    }
}

@Composable private fun FieldLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(6.dp))
}

/**
 * Adding a Provider: bring-your-own-key (BYOK) preset form only.
 * The official free relay is built in, always first in the list and cannot be
 * deleted, so there is no official/self-hosted tab here anymore.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AddProviderScreen(state: AiUiState, onBack: () -> Unit, actions: AiInterfaceActions) {
    var byokKind by rememberSaveable { mutableStateOf(AiProviderKind.DEEPSEEK) }
    var byokBase by rememberSaveable(byokKind) {
        mutableStateOf(displayBaseUrl(null, ProviderUiPolicy.preset(byokKind)))
    }
    var byokAppendV1 by rememberSaveable(byokKind) {
        mutableStateOf(appendV1For(displayBaseUrl(null, ProviderUiPolicy.preset(byokKind))))
    }
    var byokMode by rememberSaveable(byokKind) {
        mutableStateOf(ProviderUiPolicy.preset(byokKind).defaultMode)
    }
    var byokKey by remember(byokKind) { mutableStateOf("") }

    // After a successful save, return to the Provider list; on failure stay and show the message.
    var awaitingSave by rememberSaveable { mutableStateOf(false) }
    var sawRunning by rememberSaveable { mutableStateOf(false) }
    var baselineMessage by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.providerOperationRunning, state.providerOperationMessage) {
        if (awaitingSave && state.providerOperationRunning) sawRunning = true
        val message = state.providerOperationMessage
        if (awaitingSave && !state.providerOperationRunning && message != null && (sawRunning || message != baselineMessage)) {
            awaitingSave = false
            sawRunning = false
            if (!state.providerOperationError) onBack()
        }
    }
    fun beginSave() {
        baselineMessage = state.providerOperationMessage
        sawRunning = false
        awaitingSave = true
    }

    Scaffold(containerColor = Color.Transparent, topBar = { TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent), title = { Text("新增 Provider") }, navigationIcon = { Back(onBack) }) }) { p ->
        LazyColumn(
            Modifier.fillMaxSize().padding(p),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(
                    "自备 OpenAI 兼容 Key（密钥仅存本机加密存储）。官方免费中转已内置在 Provider 列表第一位，无需添加。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item { PresetChips(byokKind) { byokKind = it } }
            item {
                FieldLabel("API Base URL")
                OutlinedTextField(byokBase, { byokBase = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            item { SwitchRow("自动追加 /v1", byokAppendV1) { byokAppendV1 = it } }
            item { ApiModeChips(byokMode) { byokMode = it } }
            item {
                FieldLabel("API Key（仅加密存于本机）")
                OutlinedTextField(
                    byokKey, { byokKey = it },
                    placeholder = { Text("sk-…") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            }
            item { Text("保存后将自动获取可用模型并设为默认 Provider，模型在 AI 助手主界面选择。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item {
                Button(
                    onClick = {
                        val preset = ProviderUiPolicy.preset(byokKind)
                        val now = System.currentTimeMillis()
                        val entity = AiProviderEntity(
                            displayName = uniqueProviderName(preset.label, state.providers),
                            kind = byokKind,
                            baseUrl = byokBase.trim(),
                            modelId = preset.model,
                            createdAt = now, updatedAt = now, sortOrder = state.providers.size,
                            apiMode = byokMode,
                            appendV1 = byokAppendV1,
                            enabled = true,
                        )
                        beginSave()
                        actions.save(entity, byokKey.toCharArray())
                        byokKey = ""
                    },
                    enabled = !state.providerOperationRunning && byokBase.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text(if (state.providerOperationRunning) "保存中…" else "保存配置") }
            }
            item {
                state.providerOperationMessage?.let {
                    Text(it, color = if (state.providerOperationError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
                Text(
                    "仅发送所选会话预览，不附带密码与凭证。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Editing a Provider uses the same preset form as adding one
 * (preset chips + Base URL + Key), plus 自动追加 /v1 and Chat/Responses.
 * The official relay is read-only here: every field is locked, there is no
 * save / clear-token action, only viewing plus Quick Test / model management.
 * Setting it as default happens on the Provider list, not on this page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ProviderEditorScreen(state: AiUiState, id: String?, presetName: String?, actions: ProviderEditorActions, onBack: () -> Unit, onModels: (String) -> Unit, onTest: (String?) -> Unit) {
    val current = state.providers.firstOrNull { it.id == id }
    val preset = runCatching { AiProviderPreset.valueOf(presetName ?: "CUSTOM") }.getOrDefault(AiProviderPreset.CUSTOM)
    val isOfficial = (current?.entity?.kind ?: AiProviderKind.valueOf(preset.name)) == AiProviderKind.OFFICIAL
    var kind by rememberSaveable(id, presetName) { mutableStateOf(current?.entity?.kind ?: AiProviderKind.valueOf(preset.name)) }
    var name by rememberSaveable(id, presetName) { mutableStateOf(if (isOfficial) OfficialAiRelay.DISPLAY_NAME else current?.displayName ?: preset.label) }
    var base by rememberSaveable(id, presetName) {
        mutableStateOf(if (isOfficial) OfficialAiRelay.BASE_URL else current?.entity?.baseUrl ?: displayBaseUrl(null, preset))
    }
    var appendV1 by rememberSaveable(id, presetName) {
        mutableStateOf(if (isOfficial) true else current?.entity?.appendV1 ?: appendV1For(displayBaseUrl(null, preset)))
    }
    var mode by rememberSaveable(id, presetName) { mutableStateOf(if (isOfficial) AiApiMode.CHAT_COMPLETIONS else current?.entity?.apiMode ?: preset.defaultMode) }
    var key by remember(id, presetName) { mutableStateOf("") }
    var makeDefault by rememberSaveable(id) { mutableStateOf(current?.id == state.config.providerId) }
    var deleteConfirm by rememberSaveable { mutableStateOf(false) }
    if (deleteConfirm && !isOfficial) AlertDialog(
        onDismissRequest = { deleteConfirm = false },
        title = { Text("删除 Provider？") },
        text = { Text("配置、模型和对应密钥将删除；默认项会安全回退。") },
        confirmButton = { Button(onClick = { current?.let { actions.delete(it.id) }; deleteConfirm = false; onBack() }) { Text("删除") } },
        dismissButton = { TextButton(onClick = { deleteConfirm = false }) { Text("取消") } },
    )
    Scaffold(containerColor = Color.Transparent, topBar = { TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent), title = { Text(when { isOfficial -> "官方 Provider"; current == null -> "配置 Provider"; else -> "编辑 Provider" }) }, navigationIcon = { Back(onBack) }) }) { p ->
        LazyColumn(
            Modifier.fillMaxSize().padding(p),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(
                    if (isOfficial) "官方免费中转已内置，固定在 Provider 列表第一位，无法删除或修改；免填 Key 即可直接使用。设为默认在 Provider 列表右侧操作。"
                    else "自备 OpenAI 兼容 Key（密钥仅存本机加密存储）。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!isOfficial) item {
                PresetChips(kind) { selected ->
                    val oldLabel = runCatching { ProviderUiPolicy.preset(kind).label }.getOrNull()
                    kind = selected
                    val selectedPreset = ProviderUiPolicy.preset(selected)
                    if (name.isBlank() || name == oldLabel) name = selectedPreset.label
                    base = displayBaseUrl(null, selectedPreset)
                    appendV1 = appendV1For(base)
                    mode = selectedPreset.defaultMode
                }
            }
            item {
                FieldLabel("名称")
                OutlinedTextField(if (isOfficial) OfficialAiRelay.DISPLAY_NAME else name, { name = it }, singleLine = true, enabled = !isOfficial, modifier = Modifier.fillMaxWidth())
            }
            item {
                FieldLabel(if (isOfficial) "中转 Base URL" else "API Base URL")
                OutlinedTextField(if (isOfficial) OfficialAiRelay.BASE_URL else base, { base = it }, singleLine = true, enabled = !isOfficial, modifier = Modifier.fillMaxWidth())
            }
            item { SwitchRow("自动追加 /v1", isOfficial || appendV1, enabled = !isOfficial) { appendV1 = it } }
            item { ApiModeChips(if (isOfficial) AiApiMode.CHAT_COMPLETIONS else mode, enabled = !isOfficial) { mode = it } }
            item {
                FieldLabel(
                    when {
                        isOfficial -> "中转令牌（无需填写）"
                        current?.hasApiKey == true -> "API Key（已配置，留空保留）"
                        else -> "API Key（仅加密存于本机）"
                    }
                )
                OutlinedTextField(
                    key, { key = it },
                    placeholder = { Text(when { isOfficial -> "免填，无需令牌"; current?.hasApiKey == true -> "已配置，留空保留"; else -> "sk-…" }) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true, enabled = !isOfficial, modifier = Modifier.fillMaxWidth(),
                )
            }
            item { SwitchRow("设为默认 Provider", if (isOfficial) current?.id == state.config.providerId else makeDefault, enabled = !isOfficial) { makeDefault = it } }
            if (!isOfficial) item {
                Button(
                    onClick = {
                        val now = System.currentTimeMillis()
                        val entity = (current?.entity ?: AiProviderEntity(
                            displayName = name, kind = kind, baseUrl = base,
                            createdAt = now, updatedAt = now, sortOrder = state.providers.size,
                        )).copy(
                            displayName = if (isOfficial) OfficialAiRelay.DISPLAY_NAME else name.trim(),
                            kind = kind,
                            baseUrl = base.trim(),
                            appendV1 = appendV1,
                            apiMode = mode,
                            enabled = true,
                            sortOrder = if (isOfficial) -1 else (current?.entity?.sortOrder ?: state.providers.size),
                        )
                        actions.save(entity, key.toCharArray(), makeDefault)
                        key = ""
                    },
                    enabled = !state.providerOperationRunning && name.isNotBlank() && base.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text(if (state.providerOperationRunning) "保存中…" else "保存配置") }
            }
            if (current != null) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onTest(current.id) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Quick Test") }
                        OutlinedButton(onClick = { onModels(current.id) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("管理模型") }
                    }
                }
                if (current.hasApiKey && !isOfficial) item {
                    TextButton(onClick = { actions.clearKey(current.id) }, Modifier.fillMaxWidth()) { Text("清除 API Key") }
                }
                if (!isOfficial) item {
                    TextButton(onClick = { deleteConfirm = true }, Modifier.fillMaxWidth()) {
                        Text("删除 Provider", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            item {
                state.providerOperationMessage?.let {
                    Text(it, color = if (state.providerOperationError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
                Text("仅发送所选会话预览，不附带密码与凭证。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

data class ProviderEditorActions(val save:(AiProviderEntity,CharArray,Boolean)->Unit,val delete:(String)->Unit,val clearKey:(String)->Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ProviderModelsScreen(state:AiUiState,providerId:String,onBack:()->Unit,onAdd:(String,String?)->Unit,onDelete:(String)->Unit,onRefresh:(String)->Unit){
 val provider=state.providers.firstOrNull{it.id==providerId};var model by rememberSaveable{mutableStateOf("")};var alias by rememberSaveable{mutableStateOf("")}
 Scaffold(containerColor=Color.Transparent,topBar={TopAppBar(colors=TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),title={Text("${provider?.displayName?:"Provider"} · 模型")},navigationIcon={Back(onBack)})}){p->LazyColumn(Modifier.fillMaxSize().padding(p),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
  item{OutlinedButton(onClick={onRefresh(providerId)},enabled=!state.providerOperationRunning,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(state.providerOperationRunning)"获取中…" else "重新获取可用模型")};Text("添加 Provider 时已自动获取；这里仅作失败重试，手动模型会保留。模型在 AI 助手主界面选择。",style=MaterialTheme.typography.bodySmall)}
  provider?.let{pr->items(pr.models,key={it.id}){m->Card{ListItem(headlineContent={Text(m.alias?:m.modelId)},supportingContent={Text("${m.modelId} · ${m.origin}")},trailingContent={TextButton(onClick={onDelete(m.id)}){Text("删除")}})}}}
  item{OutlinedTextField(model,{model=it},label={Text("模型 ID")},modifier=Modifier.fillMaxWidth());OutlinedTextField(alias,{alias=it},label={Text("别名（可选）")},modifier=Modifier.fillMaxWidth());Button(onClick={onAdd(model,alias.ifBlank{null});model="";alias=""},enabled=model.isNotBlank(),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("手动添加")};state.providerOperationMessage?.let{Text(it)}}
 }}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ProviderQuickTestScreen(state:AiUiState,providerId:String?,modelEntryId:String?,onBack:()->Unit,onRun:(String?,String?,AiProviderEntity?,CharArray)->Unit,onCancel:()->Unit){
 val saved=state.providers.firstOrNull{it.id==providerId};var base by rememberSaveable{mutableStateOf("")};var model by rememberSaveable{mutableStateOf("")};var key by remember{mutableStateOf("")};var mode by rememberSaveable{mutableStateOf(AiApiMode.CHAT_COMPLETIONS)};var confirm by rememberSaveable{mutableStateOf(false)}
 if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("开始 Quick Test？")},text={Text("将发送固定 ping，不含聊天内容；草稿配置和临时 Key 不会落盘。")},confirmButton={Button(onClick={confirm=false;val n=System.currentTimeMillis();val draft=if(saved==null)AiProviderEntity(displayName="临时草稿",baseUrl=base,modelId=model,createdAt=n,updatedAt=n,sortOrder=0,apiMode=mode)else null;onRun(providerId,modelEntryId,draft,key.toCharArray());key=""}){Text("确认联网")}},dismissButton={TextButton(onClick={confirm=false}){Text("取消")}})
 Scaffold(containerColor=Color.Transparent,topBar={TopAppBar(colors=TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),title={Text("Provider Quick Test")},navigationIcon={Back(onBack)})}){p->Column(Modifier.fillMaxSize().padding(p).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Text(saved?.let{"${it.displayName} · ${it.endpointHost} · ${it.models.firstOrNull{x->x.id==modelEntryId}?.modelId?:it.modelId}"}?:"测试未保存草稿",style=MaterialTheme.typography.titleMedium)
  if(saved==null){OutlinedTextField(value=base,onValueChange={base=it},label={Text("Base URL")},modifier=Modifier.fillMaxWidth());OutlinedTextField(value=model,onValueChange={model=it},label={Text("模型 ID")},modifier=Modifier.fillMaxWidth());OutlinedTextField(value=key,onValueChange={key=it},label={Text("临时 API Key")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth());Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(mode==AiApiMode.CHAT_COMPLETIONS,{mode=AiApiMode.CHAT_COMPLETIONS},{Text("Chat")});FilterChip(mode==AiApiMode.RESPONSES,{mode=AiApiMode.RESPONSES},{Text("Responses")})}}
  if(state.testStatus=="测试中…"){CircularProgressIndicator();OutlinedButton(onClick=onCancel){Text("取消")}}else Button(onClick={confirm=true},enabled=saved!=null||(base.isNotBlank()&&model.isNotBlank()&&key.isNotBlank()),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("运行固定 ping")}
  state.testStatus?.let{Text(it,color=if(it.contains("失败"))MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)};Text("响应正文不会保存；错误仅显示安全分类。",style=MaterialTheme.typography.bodySmall)
 }}
}

@Composable private fun Back(onBack:()->Unit)=IconButton(onClick=onBack,modifier=Modifier.sizeIn(minWidth=48.dp,minHeight=48.dp)){Icon(Icons.AutoMirrored.Filled.ArrowBack,"返回")}
@Composable private fun SwitchRow(text:String,checked:Boolean,enabled:Boolean=true,onChange:(Boolean)->Unit)=ListItem(headlineContent={Text(text)},trailingContent={Switch(checked,onChange,enabled=enabled)},colors=ListItemDefaults.colors(containerColor=androidx.compose.ui.graphics.Color.Transparent),modifier=Modifier.clickable(enabled=enabled){onChange(!checked)})

@Preview(name="Phone",widthDp=412,heightDp=892,showBackground=true) @Preview(name="Tablet",widthDp=840,heightDp=900,showBackground=true) @Composable private fun ProviderPreview(){RedNoteNotifyEvoTheme(dynamicColor=false){ProviderListScreen(AiUiState(), {}, {}, {}, {})}}
@Preview(name="Dark",widthDp=412,heightDp=892,showBackground=true,uiMode=0x20) @Composable private fun ProviderDarkPreview(){RedNoteNotifyEvoTheme(dynamicColor=false){AddProviderScreen(AiUiState(), {}, AiInterfaceActions(save = { _, _ -> }))}}
