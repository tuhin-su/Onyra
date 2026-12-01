package com.qrmesh.app.service

import android.app.Service
import android.content.Intent
import android.os.IBinder

class ConnectionForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}
