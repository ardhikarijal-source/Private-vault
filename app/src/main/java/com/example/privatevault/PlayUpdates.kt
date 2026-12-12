package com.example.privatevault

import android.app.Activity
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability

internal fun installedByPlay(ctx: Context): Boolean = runCatching {
    val manager = ctx.packageManager
    if (Build.VERSION.SDK_INT >= 30) manager.getInstallSourceInfo(ctx.packageName).installingPackageName
    else manager.getInstallerPackageName(ctx.packageName)
}.getOrNull() == "com.android.vending"

@Composable
internal fun PlayUpdates(activity: Activity, manualRequest: Int) {
    val manager = remember { AppUpdateManagerFactory.create(activity) }
    val owner = LocalLifecycleOwner.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }
    DisposableEffect(owner, manualRequest) {
        var active = true
        var offered = false
        var querying = false
        fun check() {
            if (querying) return
            querying = true
            manager.appUpdateInfo.addOnCompleteListener { task ->
                querying = false
                if (!active || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@addOnCompleteListener
                val info = if (task.isSuccessful) task.result else null
                val resume = info?.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
                if (info != null && (resume || (!offered && info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                            info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)))) {
                    offered = true
                    runCatching { manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build()) }
                        .onFailure { Toast.makeText(activity, "Pembaruan tidak dapat dibuka.", Toast.LENGTH_LONG).show() }
                } else if (!offered && manualRequest > 0) {
                    offered = true
                    Toast.makeText(activity, if (info == null) "Google Play tidak dapat diperiksa." else "Tidak ada pembaruan langsung yang tersedia.", Toast.LENGTH_LONG).show()
                }
            }
        }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) check() }
        owner.lifecycle.addObserver(observer)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) check()
        onDispose { active = false; owner.lifecycle.removeObserver(observer) }
    }
}
