package com.wye.orbis.data.audio

import android.content.*
import android.os.*
import com.wye.netease.NetEase
import com.wye.netease.SessionService
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicInteger

/** Bind only for user-initiated cloud operations, not while browsing the home feed. */
internal class CloudSession(private val context: Context) {
    private val sequence = AtomicInteger()

    suspend fun playlist(id: Long) = withContext(Dispatchers.IO) {
        NetEase.sessionPlaylist(request(SessionService.PLAYLIST, id), id).asPlaylist()
    }

    suspend fun playback(id: Long) = NetEase.sessionPlayback(request(SessionService.PLAY, id), id)

    private suspend fun request(operation: Int, id: Long): String = withContext(Dispatchers.Main.immediate) {
        require(id > 0)
        val key = sequence.incrementAndGet()
        val reply = CompletableDeferred<String>()
        val buffer = StringBuilder()
        val handler = Handler(Looper.getMainLooper()) { message ->
            if (!reply.isCompleted) {
                if (message.what == SessionService.ERROR) {
                    reply.completeExceptionally(NetEase.SourceError("无法连接网易云音乐，请检查网络后重试"))
                } else {
                    buffer.append(message.data.getString("value"))
                    if (message.what == SessionService.DONE) reply.complete(buffer.toString())
                }
            }
            true
        }
        var remote: Messenger? = null
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (reply.isCompleted) return
                val service = Messenger(binder)
                remote = service
                try {
                    service.send(Message.obtain(null, operation, key, 0).apply {
                        data.putLong("id", id)
                        replyTo = Messenger(handler)
                    })
                } catch (_: RemoteException) { onServiceDisconnected(name) }
            }
            override fun onBindingDied(name: ComponentName) = onServiceDisconnected(name)
            override fun onServiceDisconnected(name: ComponentName) {
                reply.completeExceptionally(NetEase.SourceError("网易云登录会话已断开，请重试"))
            }
        }
        if (!context.bindService(Intent(context, SessionService::class.java), connection, Context.BIND_AUTO_CREATE)) {
            throw NetEase.SourceError("网易云音源未启动")
        }
        try {
            withTimeoutOrNull(18000L) { reply.await() } ?: throw NetEase.SourceError("网易云响应超时，请重试")
        } finally {
            if (!reply.isCompleted) {
                reply.cancel()
                runCatching { remote?.send(Message.obtain(null, SessionService.CANCEL, key, 0)) }
            }
            context.unbindService(connection)
        }
    }
}
