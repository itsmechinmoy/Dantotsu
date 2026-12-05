package ani.dantotsu.connections.discord.rpc

import android.app.Service
import android.content.Intent
import android.os.IBinder
import ani.dantotsu.connections.discord.RPCManager

/**
 * Non-foreground service whose only responsibility is clearing Discord Rich Presence
 * and disconnecting/unbinding the Social SDK AIDL binder if the user swipes the app from Recents.
 */
class DiscordTaskCleanupService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isRunning = true
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        RPCManager.clearPresenceBlocking()
        isRunning = false
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }

    companion object {
        @Volatile
        var isRunning: Boolean = false
    }
}
