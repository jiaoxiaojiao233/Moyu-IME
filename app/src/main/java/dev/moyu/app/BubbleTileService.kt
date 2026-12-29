package dev.moyu.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.moyu.overlay.BubbleService
import kotlinx.coroutines.*

internal fun Context.overlayPermissionIntent() =
    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", packageName, null))

class BubbleTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listening: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        listening = scope.launch {
            BubbleService.runningState.collect { running ->
                qsTile?.apply {
                    label = getString(R.string.bubble_tile)
                    state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                    subtitle = when {
                        running -> "已开启"
                        !Settings.canDrawOverlays(this@BubbleTileService) -> "点按授权"
                        else -> "已关闭"
                    }
                    stateDescription = subtitle
                    updateTile()
                }
            }
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { toggle() } else toggle()
    }

    private fun toggle() {
        val service = Intent(this, BubbleService::class.java)
        runCatching {
            when {
                BubbleService.running -> stopService(service)
                !Settings.canDrawOverlays(this) -> {
                    startActivityAndCollapse(PendingIntent.getActivity(this, 0, overlayPermissionIntent(), PendingIntent.FLAG_IMMUTABLE))
                }
                else -> startForegroundService(service)
            }
        }.onFailure { notice("请打开墨蛟，在「管理悬浮球」中检查权限并开启") }
    }
}
