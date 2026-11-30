package dev.vantara.fordservicebook

import android.app.Application
import dev.vantara.fordservicebook.data.Docs
import dev.vantara.fordservicebook.data.Garage
import dev.vantara.fordservicebook.data.Guides
import dev.vantara.fordservicebook.data.Models
import dev.vantara.fordservicebook.data.Mot
import dev.vantara.fordservicebook.data.Notes
import dev.vantara.fordservicebook.data.Reminders
import dev.vantara.fordservicebook.data.ServiceLog
import dev.vantara.fordservicebook.data.Settings
import dev.vantara.fordservicebook.vin.FordVin

/** App-wide singletons. Small app, so no DI framework. */
class FordServiceBookApp : Application() {
    val settings by lazy { Settings(this) }
    val models by lazy { Models(this) }
    val guides by lazy { Guides(this) }
    val vin by lazy { FordVin(this) }
    val garage by lazy { Garage(this) }
    val mot by lazy { Mot(settings) }
    val docs by lazy { Docs(this) }
    val notes by lazy { Notes(this) }
    val log by lazy { ServiceLog(this) }

    override fun onCreate() {
        super.onCreate()
        instance = this
        CrashLog.install(this)
        Reminders.schedule(this)
    }

    companion object {
        lateinit var instance: FordServiceBookApp
            private set
    }
}
