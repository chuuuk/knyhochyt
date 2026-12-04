package ua.knyhochyt.reader

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.knyhochyt.reader.data.backup.BackupManager
import ua.knyhochyt.reader.ui.KnyhochytRoot
import ua.knyhochyt.reader.ui.state.AppScreen
import ua.knyhochyt.reader.ui.state.MainViewModel
import ua.knyhochyt.reader.ui.theme.AppUiThemes
import ua.knyhochyt.reader.ui.theme.ReaderThemes

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        val app = application as KnyhochytApp
        MainViewModel.Factory(app.repository, app.preferences)
    }

    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importSingleDocument(uri = uri, openImmediately = false)
        }
    }

    private val openDocumentTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            viewModel.setAndScanPrimaryFolder(treeUri)
        }
    }

    private val manageAllFilesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
            viewModel.scanEntireDevice()
        } else {
            viewModel.notifyStoragePermissionNeeded()
        }
    }

    private val readStoragePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted: Boolean ->
        if (granted) {
            viewModel.scanEntireDevice()
        } else {
            viewModel.notifyStoragePermissionNeeded()
        }
    }

    private val createBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportBackupToUri(uri)
        }
    }

    private val openBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importBackupFromUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Lock default portrait immediately (no accelerometer auto-rotation)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )

        handleIncomingViewIntent(intent)

        val appVersionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: BuildConfig.VERSION_NAME
        } catch (_: Exception) {
            BuildConfig.VERSION_NAME
        }

        setContent {
            val style by viewModel.readerStyle.collectAsStateWithLifecycle()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val appUiPalette = AppUiThemes.resolve(
                themeId = uiState.appSettings.appUiTheme,
                systemDarkTheme = systemDark,
                customColorArgb = uiState.appSettings.customThemeColorArgb,
                applyCustomEverywhere = uiState.appSettings.applyCustomColorEverywhere,
            )
            val bookPagePalette = ReaderThemes.resolvePagePalette(
                pageThemeId = style.themeId,
                appUiThemeId = uiState.appSettings.appUiTheme,
                customColorArgb = uiState.appSettings.customThemeColorArgb,
                applyCustomEverywhere = uiState.appSettings.applyCustomColorEverywhere,
            )

            // Sync manual Portrait / Landscape lock strictly without accelerometer auto-rotation
            LaunchedEffect(style.isLandscape) {
                val targetOrientation = if (style.isLandscape) {
                    ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
                if (requestedOrientation != targetOrientation) {
                    requestedOrientation = targetOrientation
                }
            }

            // Sync Android status/nav bar icon contrast with active screen's theme
            val useDarkBars = if (uiState.screen == AppScreen.READER) {
                bookPagePalette.isDark
            } else {
                appUiPalette.isDark
            }
            LaunchedEffect(useDarkBars) {
                val barStyle = if (useDarkBars) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
            }

            KnyhochytRoot(
                viewModel = viewModel,
                appVersionName = appVersionName,
                onPickBookFile = {
                    openDocumentLauncher.launch(SUPPORTED_DOCUMENT_MIMES)
                },
                onPickScanFolder = {
                    openDocumentTreeLauncher.launch(null)
                },
                onScanEntireDevice = ::requestFullDeviceScan,
                onRevokeStoragePermission = ::openAllFilesAccessSettings,
                onExportBackup = {
                    createBackupLauncher.launch(BackupManager.buildSuggestedFileName())
                },
                onImportBackup = {
                    openBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                onLaunchInstallIntent = ::launchApkInstaller,
            )
        }
    }

    private fun launchApkInstaller(installIntent: Intent) {
        try {
            if (!packageManager.canRequestPackageInstalls()) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName"),
                )
                startActivity(permIntent)
            }
            startActivity(installIntent)
        } catch (_: Exception) {
            try {
                startActivity(installIntent)
            } catch (_: Exception) {
                // Ignore if no installer activity available
            }
        }
    }

    private fun openAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pkgIntent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName"),
            )
            try {
                startActivity(pkgIntent)
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            val appSettingsIntent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName"),
            )
            startActivity(appSettingsIntent)
        }
    }

    private fun requestFullDeviceScan() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) {
                viewModel.scanEntireDevice()
            } else {
                val pkgIntent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName"),
                )
                try {
                    manageAllFilesLauncher.launch(pkgIntent)
                } catch (_: Exception) {
                    val fallbackIntent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    manageAllFilesLauncher.launch(fallbackIntent)
                }
            }
        } else {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                viewModel.scanEntireDevice()
            } else {
                readStoragePermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
    }

    override fun onPause() {
        viewModel.flushReadingProgressNow()
        super.onPause()
    }

    override fun onStop() {
        viewModel.flushReadingProgressNow()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingViewIntent(intent)
    }

    /**
     * Supports hardware Volume Up / Volume Down page turning when enabled in Controls settings.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            val isEnabledInReader = viewModel.uiState.value.let {
                it.screen == AppScreen.READER && it.appSettings.volumeButtonsTurnPage
            }
            if (isEnabledInReader) {
                // «+» (Volume Up) forward, «−» (Volume Down) back
                val delta = if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) +1 else -1
                viewModel.handleVolumeKeyStep(delta)
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            val isEnabledInReader = viewModel.uiState.value.let {
                it.screen == AppScreen.READER && it.appSettings.volumeButtonsTurnPage
            }
            if (isEnabledInReader) {
                return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun handleIncomingViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        viewModel.importSingleDocument(uri = uri, openImmediately = true)
    }

    companion object {
        private val SUPPORTED_DOCUMENT_MIMES = arrayOf(
            "application/epub+zip",
            "application/x-fictionbook+xml",
            "application/x-fictionbook",
            "application/fb2",
            "application/fb2+xml",
            "text/plain",
            "application/pdf",
            "application/octet-stream",
            "application/zip",
        )
    }
}
