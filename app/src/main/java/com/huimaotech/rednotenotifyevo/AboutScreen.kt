/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: (() -> Unit)? = null,
    updateState: AppUpdateUiState = AppUpdateUiState(),
    onCheckUpdate: () -> Unit = {},
    onSelectChannel: (AppUpdateChannel) -> Unit = {},
    onSelectEndpoint: (AppUpdateEndpoint) -> Unit = {},
    onToggleAutoCheck: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
    var showChannelPicker by remember { mutableStateOf(false) }
    var showEndpointPicker by remember { mutableStateOf(false) }
    val projectUrl = stringResource(R.string.about_project_url)
    val websiteUrl = stringResource(R.string.about_website_url)
    val sponsorUrl = stringResource(R.string.about_sponsor_url)
    val licenseUrl = stringResource(R.string.about_license_url)
    val pageBg = settingsPageBackground()

    Scaffold(
        containerColor = pageBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = pageBg,
                    scrolledContainerColor = pageBg,
                ),
                title = { Text(stringResource(R.string.about_title), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.about_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 420.dp),
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                end = 16.dp,
                bottom = innerPadding.calculateBottomPadding() + 32.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    shape = RoundedCornerShape(32.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(52.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    stringResource(R.string.app_name),
                                    modifier = Modifier.semantics { heading() },
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f),
                                ) {
                                    Text(
                                        stringResource(R.string.about_version, versionName),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            stringResource(R.string.about_description),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f),
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    SettingsGroupHeader("应用更新")
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SettingsActionTile(
                            title = "检查更新",
                            summary = if (updateState.checking) "正在检查新版本…" else "当前版本 v${versionName.removePrefix("v")} · 点击立即检查",
                            leadingIcon = Icons.Default.SystemUpdate,
                            shape = settingsGroupItemShape(0, 4),
                            trailing = if (updateState.checking) {
                                {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                    )
                                }
                            } else null,
                            onClick = onCheckUpdate,
                        )
                        SettingsActionTile(
                            title = "更新通道",
                            summary = "${updateState.channel.label} · ${updateState.channel.description}",
                            leadingIcon = Icons.Default.Tune,
                            shape = settingsGroupItemShape(1, 4),
                            onClick = { showChannelPicker = true },
                        )
                        SettingsActionTile(
                            title = "更新源",
                            summary = "${updateState.endpoint.label} · ${updateState.endpoint.description}",
                            leadingIcon = Icons.Default.CloudDownload,
                            shape = settingsGroupItemShape(2, 4),
                            onClick = { showEndpointPicker = true },
                        )
                        SettingsSwitchTile(
                            title = "启动时自动检查更新",
                            description = "每次冷启动应用时静默检查一次新版本",
                            checked = updateState.autoCheckEnabled,
                            shape = settingsGroupItemShape(3, 4),
                            leadingIcon = Icons.Default.Sync,
                            onCheckedChange = onToggleAutoCheck,
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column {
                        SettingsGroupHeader("项目与开源")
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SettingsActionTile(
                                title = stringResource(R.string.about_project_title),
                                summary = projectUrl,
                                leadingIcon = Icons.Default.Code,
                                shape = settingsGroupItemShape(0, 3),
                                trailing = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = { context.openWebUrl(projectUrl) },
                            )
                            SettingsActionTile(
                                title = stringResource(R.string.about_website_title),
                                summary = stringResource(R.string.about_website_host),
                                leadingIcon = Icons.Default.Language,
                                shape = settingsGroupItemShape(1, 3),
                                trailing = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = { context.openWebUrl(websiteUrl) },
                            )
                            SettingsActionTile(
                                title = stringResource(R.string.about_license_title),
                                summary = stringResource(R.string.about_license_summary),
                                leadingIcon = Icons.Default.Gavel,
                                shape = settingsGroupItemShape(2, 3),
                                trailing = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = { context.openWebUrl(licenseUrl) },
                            )
                        }
                    }
                    SponsorHighlightCard(
                        onClick = { context.openWebUrl(sponsorUrl) },
                    )
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsGroupHeader(stringResource(R.string.about_acknowledgements_title))
                    val acks = listOf(
                        stringResource(R.string.about_acknowledgement_nevolution),
                        stringResource(R.string.about_acknowledgement_wne),
                        stringResource(R.string.about_acknowledgement_fahrmony),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        acks.forEachIndexed { index, text ->
                            Surface(
                                shape = settingsGroupItemShape(index, acks.size),
                                color = settingsCardContainer(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                                )
                            }
                        }
                    }
                    SettingsFootnote(stringResource(R.string.about_acknowledgement_disclaimer))
                }
            }
        }
    }

    if (showChannelPicker) {
        val channels = AppUpdateChannel.entries
        UpdateOptionPickerDialog(
            title = "选择更新通道",
            options = channels.map { Triple(it.label, it.description, it == updateState.channel) },
            onSelect = { index -> onSelectChannel(channels[index]) },
            onDismiss = { showChannelPicker = false },
        )
    }
    if (showEndpointPicker) {
        val endpoints = AppUpdateEndpoint.entries
        UpdateOptionPickerDialog(
            title = "选择更新源",
            options = endpoints.map { Triple(it.label, it.description, it == updateState.endpoint) },
            onSelect = { index -> onSelectEndpoint(endpoints[index]) },
            onDismiss = { showEndpointPicker = false },
        )
    }
}

@Composable
internal fun SponsorHighlightCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isSystemInDarkTheme()
    val containerColor = if (dark) Color(0xFF593315) else Color(0xFFFFE0C2)
    val contentColor = if (dark) Color(0xFFFFC48A) else Color(0xFF9A4E00)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        modifier = modifier
            .fillMaxWidth()
            .semantics { role = Role.Button },
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 72.dp)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Favorite,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(28.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.about_sponsor_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                )
                Text(
                    text = stringResource(R.string.about_sponsor_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.85f),
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Preview(name = "About - Phone", widthDp = 412, heightDp = 892, showBackground = true)
@Preview(name = "About - Tablet", widthDp = 840, heightDp = 900, showBackground = true)
@Composable
private fun AboutScreenPreview() {
    RedNoteNotifyEvoTheme(dynamicColor = false) {
        AboutScreen(onBack = {})
    }
}

internal fun Context.openWebUrl(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.about_open_link_failed, Toast.LENGTH_LONG).show()
    } catch (_: SecurityException) {
        Toast.makeText(this, R.string.about_open_link_failed, Toast.LENGTH_LONG).show()
    }
}
