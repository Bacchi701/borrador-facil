package com.borradorfacil

import android.app.Application

class BorradorApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
