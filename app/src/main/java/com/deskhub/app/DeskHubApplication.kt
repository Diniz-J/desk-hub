package com.deskhub.app

import android.app.Application
import com.deskhub.app.di.ServiceLocator

/**
 * Application entry point. Owns the single [ServiceLocator] instance so
 * every ViewModel can reach the repositories without spinning up a new
 * Room database or DataStore per screen.
 */
class DeskHubApplication : Application() {
    lateinit var serviceLocator: ServiceLocator
        private set

    override fun onCreate() {
        super.onCreate()
        serviceLocator = ServiceLocator(this)
    }
}
