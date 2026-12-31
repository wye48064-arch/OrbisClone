package com.wye.orbis.ui.audio

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.wye.netease.NetEase
import com.wye.netease.NetEaseActivity
import com.wye.orbis.OrbisApplication
import kotlinx.coroutines.launch

enum class CloudAction { Sync, Logout, Remove }

@Composable
internal fun rememberCloudAccount(): (CloudAction) -> Unit {
    val context = LocalContext.current
    val store = (context.applicationContext as OrbisApplication).container.musicSourceStore
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf(CloudAction.Sync) }
    val launch = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) scope.launch {
            if (pending == CloudAction.Remove) store.delete(NetEase.ID)
            store.refreshPersonal()
        }
    }
    return { action ->
        pending = action
        launch.launch(Intent(context, NetEaseActivity::class.java)
            .putExtra(NetEaseActivity.CLEAR, action != CloudAction.Sync))
    }
}
