package com.aistudio.rakanstudio.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aistudio.rakanstudio.BuildConfig
import com.aistudio.rakanstudio.update.ApkUpdateManager
import com.aistudio.rakanstudio.update.AppSigningInfo
import com.aistudio.rakanstudio.update.UpdateManifest
import com.aistudio.rakanstudio.update.UpdateRelease
import com.aistudio.rakanstudio.update.UpdateRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class UpdateStatus {
    Idle,
    Checking,
    UpToDate,
    Available,
    Downloading,
    ReadyToInstall,
    InstallLaunched,
    NeedsPermission,
    Failed,
}

data class UpdateUiState(
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    val status: UpdateStatus = UpdateStatus.Idle,
    val manifest: UpdateManifest? = null,
    val available: UpdateRelease? = null,
    val error: String? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSecond: Long = 0L,
    val pendingApkPath: String? = null,
    val lastCheckedAt: Long? = null,
    val autoCheckOnStart: Boolean = true,
    val installedSigningSha256: String? = null,
    val diagnostics: List<String> = emptyList(),
    val lastSource: String? = null,
    val usedPatch: Boolean = false,
    val phase: String = "",
    val lastDownloadedBytes: Long = 0L,
) {
    /** Delta available for the currently installed version (smaller download). */
    val deltaAvailable: Boolean
        get() = available?.hasPatchFor(currentVersionCode) == true

    val progressFraction: Float
        get() = when {
            totalBytes > 0L -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            status == UpdateStatus.Downloading -> 0f
            else -> 0f
        }

    val hasPendingUpdate: Boolean
        get() = available != null && status != UpdateStatus.InstallLaunched
}

class UpdateViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val repository = UpdateRepository()
    private val installer = ApkUpdateManager(application)

    private val _state = MutableStateFlow(
        UpdateUiState(
            autoCheckOnStart = prefs.getBoolean(KEY_AUTO_CHECK, true),
            installedSigningSha256 = AppSigningInfo.sha256(application),
            pendingApkPath = prefs.getString(KEY_PENDING_APK, null)
                ?.let { File(it) }?.takeIf { it.exists() }?.absolutePath,
        )
    )
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    init {
        if (prefs.getBoolean(KEY_AUTO_CHECK, true)) {
            checkForUpdates(silent = true)
        }
    }

    /** Called on app resume: checks silently if the last check is old. */
    fun checkIfStale(maxAgeMs: Long = 10 * 60 * 1000L) {
        if (!_state.value.autoCheckOnStart) return
        val last = _state.value.lastCheckedAt
        if (last == null || System.currentTimeMillis() - last > maxAgeMs) {
            val busy = _state.value.status == UpdateStatus.Downloading ||
                _state.value.status == UpdateStatus.ReadyToInstall ||
                _state.value.status == UpdateStatus.InstallLaunched ||
                _state.value.status == UpdateStatus.Checking
            if (!busy) checkForUpdates(silent = true)
        }
    }

    fun setAutoCheckOnStart(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CHECK, enabled).apply()
        _state.update { it.copy(autoCheckOnStart = enabled) }
    }

    fun checkForUpdates(silent: Boolean = false) {
        if (checkJob?.isActive == true) return
        if (!silent) {
            _state.update { it.copy(status = UpdateStatus.Checking, error = null) }
        }
        checkJob = viewModelScope.launch {
            runCatching { repository.fetchManifest() }
                .onSuccess { outcome ->
                    val manifest = outcome.manifest
                    val available = repository.selectAvailable(manifest, BuildConfig.VERSION_CODE)
                    _state.update { current ->
                        current.copy(
                            manifest = manifest,
                            diagnostics = outcome.log,
                            lastSource = outcome.source,
                            available = available,
                            status = if (available != null) UpdateStatus.Available else UpdateStatus.UpToDate,
                            error = null,
                            lastCheckedAt = System.currentTimeMillis(),
                            pendingApkPath = available?.let { installer.downloadedApk(it)?.absolutePath }
                                ?: current.pendingApkPath,
                        )
                    }
                    prefs.edit().putBoolean(KEY_SEEN_FIRST_CHECK, true).apply()
                }
                .onFailure { throwable ->
                    if (throwable !is CancellationException) {
                        _state.update { current ->
                            current.copy(
                                status = if (silent && current.available != null) current.status else UpdateStatus.Failed,
                                error = throwable.message ?: "تعذّر الوصول إلى خادم التحديثات",
                                lastCheckedAt = System.currentTimeMillis(),
                                diagnostics = current.diagnostics + "— انتهت كل المحاولات —",
                            )
                        }
                    }
                }
        }
    }

    /** Called after the user confirms "هل تريد التحديث؟". */
    fun downloadAndInstall() {
        val release = _state.value.available ?: return
        if (downloadJob?.isActive == true) return
        if (!installer.canInstallPackages()) {
            _state.update { it.copy(status = UpdateStatus.NeedsPermission) }
            return
        }

        // Already downloaded in a previous session? Go straight to the installer.
        installer.downloadedApk(release)?.let { cached ->
            launchInstaller(cached)
            return
        }

        _state.update {
            it.copy(
                status = UpdateStatus.Downloading,
                downloadedBytes = 0L,
                totalBytes = if (release.hasPatchFor(BuildConfig.VERSION_CODE)) release.patchSize else release.sizeBytes,
                speedBytesPerSecond = 0L,
                error = null,
                usedPatch = release.hasPatchFor(BuildConfig.VERSION_CODE),
                phase = if (release.hasPatchFor(BuildConfig.VERSION_CODE)) "جارٍ تنزيل التحديث الجزئي" else "جارٍ تنزيل الحزمة الكاملة",
            )
        }

        downloadJob = viewModelScope.launch {
            runCatching {
                installer.cleanup(keep = null)
                installer.prepareUpdate(
                    release = release,
                    onPhase = { phase -> _state.update { it.copy(phase = phase) } },
                    onProgress = { downloaded, total, speed ->
                        _state.update { current ->
                            current.copy(
                                downloadedBytes = downloaded,
                                totalBytes = if (total > 0) total else current.totalBytes,
                                speedBytesPerSecond = speed,
                            )
                        }
                    },
                )
            }.onSuccess { prepared ->
                prefs.edit().putString(KEY_PENDING_APK, prepared.file.absolutePath).apply()
                _state.update {
                    it.copy(
                        status = UpdateStatus.ReadyToInstall,
                        pendingApkPath = prepared.file.absolutePath,
                        downloadedBytes = prepared.file.length(),
                        totalBytes = prepared.file.length(),
                        speedBytesPerSecond = 0L,
                        usedPatch = prepared.usedPatch,
                        lastDownloadedBytes = prepared.downloadedBytes,
                        phase = if (prepared.usedPatch) "تم تطبيق التحديث الجزئي" else "تم تنزيل الحزمة الكاملة",
                    )
                }
                launchInstaller(prepared.file)
            }.onFailure { throwable ->
                if (throwable !is CancellationException) {
                    _state.update {
                        it.copy(
                            status = UpdateStatus.Failed,
                            error = throwable.message ?: "فشل تنزيل حزمة التحديث",
                            speedBytesPerSecond = 0L,
                            phase = "",
                        )
                    }
                }
            }
        }
    }

    fun installPending() {
        val path = _state.value.pendingApkPath ?: return
        val file = File(path)
        if (!installer.canInstallPackages()) {
            _state.update { it.copy(status = UpdateStatus.NeedsPermission) }
            return
        }
        if (!file.exists()) {
            _state.update { it.copy(status = UpdateStatus.Available, pendingApkPath = null, error = null) }
            return
        }
        launchInstaller(file)
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        installer.cleanup(keep = null)
        _state.update {
            it.copy(
                status = if (it.available != null) UpdateStatus.Available else UpdateStatus.Idle,
                downloadedBytes = 0L,
                speedBytesPerSecond = 0L,
            )
        }
    }

    fun onPermissionGranted() {
        val current = _state.value
        when {
            current.pendingApkPath != null -> installPending()
            current.available != null -> {
                _state.update { it.copy(status = UpdateStatus.Available) }
                downloadAndInstall()
            }
        }
    }

    fun openUnknownSourcesSettings() {
        installer.unknownSourcesSettingsIntent()?.let { intent ->
            runCatching { getApplication<Application>().startActivity(intent) }
        }
    }

    fun openReleasePage(url: String) = installer.openReleasePage(url)

    fun clearDownloads() {
        downloadJob?.cancel()
        downloadJob = null
        installer.cleanup(keep = null)
        prefs.edit().remove(KEY_PENDING_APK).apply()
        _state.update {
            it.copy(
                pendingApkPath = null,
                downloadedBytes = 0L,
                totalBytes = 0L,
                status = if (it.available != null) UpdateStatus.Available else UpdateStatus.Idle,
                error = null,
            )
        }
    }

    fun cachedDownloadBytes(): Long = installer.cachedBytes()

    private fun launchInstaller(file: File) {
        val launched = installer.install(file)
        _state.update {
            it.copy(
                status = if (launched) UpdateStatus.InstallLaunched else UpdateStatus.Failed,
                error = if (launched) null else "لم يتم العثور على مثبّت الحزم في النظام",
            )
        }
    }

    companion object {
        private const val PREFS = "rakan_settings"
        private const val KEY_AUTO_CHECK = "auto_check_on_start"
        private const val KEY_SEEN_FIRST_CHECK = "seen_first_check"
        private const val KEY_PENDING_APK = "pending_apk_path"
    }
}
