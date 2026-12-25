/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long) : UpdateDownloadState
    data class ReadyToInstall(val apkFile: File) : UpdateDownloadState
    data class Failed(val message: String) : UpdateDownloadState
}

data class AppUpdateUiState(
    val currentVersion: String = "",
    val checking: Boolean = false,
    val autoCheckEnabled: Boolean = true,
    val channel: AppUpdateChannel = AppUpdateChannel.OFFICIAL,
    val endpoint: AppUpdateEndpoint = AppUpdateEndpoint.AUTO,
    val availableUpdate: AppUpdateInfo? = null,
    val downloadState: UpdateDownloadState = UpdateDownloadState.Idle,
)

class AppUpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val updateClient = AppUpdateClient()
    private val currentVersion: String = runCatching {
        application.packageManager.getPackageInfo(application.packageName, 0).versionName
    }.getOrNull().orEmpty()

    private val _state = MutableStateFlow(
        AppUpdateUiState(
            currentVersion = currentVersion,
            autoCheckEnabled = Prefs.isAutoCheckUpdateEnabled(application),
            channel = Prefs.updateChannel(application, currentVersion),
            endpoint = Prefs.updateEndpoint(application),
        )
    )
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    fun setAutoCheckEnabled(enabled: Boolean) {
        Prefs.setAutoCheckUpdateEnabled(getApplication(), enabled)
        _state.update { it.copy(autoCheckEnabled = enabled) }
    }

    fun setChannel(channel: AppUpdateChannel) {
        Prefs.setUpdateChannel(getApplication(), channel)
        _state.update { it.copy(channel = channel) }
    }

    fun setEndpoint(endpoint: AppUpdateEndpoint) {
        Prefs.setUpdateEndpoint(getApplication(), endpoint)
        _state.update { it.copy(endpoint = endpoint) }
    }

    /** Runs silently at most once per process launch when auto-check is enabled. */
    fun checkOnStartupIfAllowed() {
        val current = _state.value
        if (!startupGate.consume(current.autoCheckEnabled)) return
        if (currentVersion.isBlank()) return
        viewModelScope.launch {
            val outcome = updateClient.checkForUpdate(
                currentVersion = currentVersion,
                channel = current.channel,
                endpoint = current.endpoint,
            )
            if (outcome is UpdateCheckOutcome.UpdateAvailable) {
                AppTelemetry.trackAppUpdate(getApplication(), "update_available")
                _state.update {
                    it.copy(
                        availableUpdate = outcome.info,
                        downloadState = UpdateDownloadState.Idle,
                    )
                }
            }
        }
    }

    fun checkManually(context: Context) {
        if (_state.value.checking) return
        if (currentVersion.isBlank()) {
            Toast.makeText(context, "无法读取当前版本号", Toast.LENGTH_SHORT).show()
            return
        }
        checkJob?.cancel()
        _state.update { it.copy(checking = true) }
        val snap = _state.value
        checkJob = viewModelScope.launch {
            val outcome = updateClient.checkForUpdate(
                currentVersion = currentVersion,
                channel = snap.channel,
                endpoint = snap.endpoint,
            )
            _state.update { it.copy(checking = false) }
            when (outcome) {
                is UpdateCheckOutcome.UpdateAvailable -> {
                    AppTelemetry.trackAppUpdate(getApplication(), "update_available")
                    _state.update {
                        it.copy(
                            availableUpdate = outcome.info,
                            downloadState = UpdateDownloadState.Idle,
                        )
                    }
                }
                is UpdateCheckOutcome.UpToDate -> {
                    Toast.makeText(context, "已是最新版本（v${outcome.currentVersion.removePrefix("v")}）", Toast.LENGTH_SHORT).show()
                }
                is UpdateCheckOutcome.Failed -> {
                    Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun startDownloadAndInstall(context: Context) {
        val info = _state.value.availableUpdate ?: return
        val currentDownload = _state.value.downloadState
        if (currentDownload is UpdateDownloadState.ReadyToInstall && currentDownload.apkFile.exists()) {
            AppUpdateInstaller.installApk(context, currentDownload.apkFile)
            return
        }
        if (currentDownload is UpdateDownloadState.Downloading) return
        downloadJob?.cancel()
        AppTelemetry.trackAppUpdate(getApplication(), "update_download")
        val updatesDir = File(getApplication<Application>().cacheDir, "updates")
        _state.update { it.copy(downloadState = UpdateDownloadState.Downloading(0L, info.sizeBytes)) }
        downloadJob = viewModelScope.launch {
            try {
                val apkFile = updateClient.downloadApk(updatesDir, info) { downloaded, total ->
                    _state.update {
                        it.copy(downloadState = UpdateDownloadState.Downloading(downloaded, total))
                    }
                }
                _state.update { it.copy(downloadState = UpdateDownloadState.ReadyToInstall(apkFile)) }
                AppUpdateInstaller.installApk(context, apkFile)
            } catch (e: CancellationException) {
                _state.update { it.copy(downloadState = UpdateDownloadState.Idle) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        downloadState = UpdateDownloadState.Failed(
                            e.message ?: "下载失败，请尝试浏览器下载"
                        )
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _state.update { it.copy(downloadState = UpdateDownloadState.Idle) }
    }

    fun dismissUpdateSheet() {
        downloadJob?.cancel()
        downloadJob = null
        _state.update {
            it.copy(
                availableUpdate = null,
                downloadState = UpdateDownloadState.Idle,
            )
        }
    }

    companion object {
        private val startupGate = ProcessStartupUpdateCheckGate()
    }
}
