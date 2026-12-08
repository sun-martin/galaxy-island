package com.galaxyisland.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.galaxyisland.IslandApp

/** Wakes the app when a timer ends even if the process was killed in the meantime. */
class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        IslandApp.instance.timer.finish()
    }
}
