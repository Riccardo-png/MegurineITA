package moe.megurine.music.ui.activities
import moe.megurine.music.ui.actions.AppActions
import moe.megurine.music.ui.actions.LocalAppActions
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import moe.megurine.music.CrashReport
import moe.megurine.music.music.playback.MiPlayAudioManager
import moe.megurine.music.music.store.CoverLoader
import moe.megurine.music.music.store.WallpaperManager
import moe.megurine.music.ui.theme.MegurineTheme
import moe.megurine.music.ui.utils.WindowFocusState
import moe.megurine.music.ui.utils.applyThemeAwareSystemBars
import android.graphics.Color as AndroidColor

private val StartupPermissions = arrayOf(
    Manifest.permission.READ_MEDIA_AUDIO,
    Manifest.permission.POST_NOTIFICATIONS,
    Manifest.permission.BLUETOOTH_CONNECT,
)

private fun Context.missingStartupPermissions(): List<String> = StartupPermissions.filter {
    ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
}

class MainActivity : ComponentActivity() {
    private lateinit var appActions: AppActions
    companion object {
        val pendingOpenUris = MutableStateFlow<List<String>>(emptyList())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                AndroidColor.TRANSPARENT,
                AndroidColor.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        applyThemeAwareSystemBars()
        WallpaperManager.init(this)
        captureOpenIntent(intent)
        CrashReport.showIfAny(this)
        setContent {
            MegurineTheme {
                appActions = LocalAppActions.current
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions(),
                ) { permissions ->
                    if (permissions[Manifest.permission.READ_MEDIA_AUDIO] == true) {
                        scope.launch {
                            val settings = appActions.library.settings.value
                            val customFolders = (settings.scanFolders + settings.downloadTreeUri)
                                .filter { it.isNotBlank() }
                                .distinct()
                            appActions.local.scan(
                                context = context,
                                skipShortAudio = settings.skipShortAudio,
                                customFolders = customFolders,
                                shortAudioMinSeconds = settings.shortAudioMinSeconds,
                            )
                        }
                    }
                }
                LaunchedEffect(Unit) {
                    val missing = context.missingStartupPermissions()
                    if (missing.isNotEmpty()) {
                        permissionLauncher.launch(missing.toTypedArray())
                    }
                }
                MegurineApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureOpenIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        WindowFocusState.focused = hasFocus
        super.onWindowFocusChanged(hasFocus)
    }

    @Suppress("DEPRECATION")
    private fun captureOpenIntent(intent: Intent?) {
        if (intent == null) return
        val uris = buildList {
            when (intent.action) {
                Intent.ACTION_VIEW -> intent.data?.let { add(it.toString()) }
                Intent.ACTION_SEND ->
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { add(it.toString()) }
                Intent.ACTION_SEND_MULTIPLE ->
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                        ?.forEach { add(it.toString()) }
            }
        }
        if (uris.isNotEmpty()) pendingOpenUris.value = uris
    }

    override fun onStop() {
        appActions.playback.saveSession()
        super.onStop()
    }

    override fun onDestroy() {
        MiPlayAudioManager.releaseShared()
        CoverLoader.clearPinned()
        super.onDestroy()
    }
}
