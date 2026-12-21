package com.salviapicalo.app

import android.app.Application
import com.salviapicalo.app.core.AppContainer

class SalviaPicaloApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
