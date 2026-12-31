package com.ljyh.mei

import android.content.Context

/**
 * Replacement for MeiloX's Application AppContext reference in ported native helpers.
 * Set once by OrbisPluginHost in the main process; never initialized in isolated sandbox.
 */
@Volatile
internal var meiloXHostApplicationContext: Context? = null

object AppContext {
    val instance: Context
        get() = meiloXHostApplicationContext
            ?: throw IllegalStateException("MeiloX plugin host context is not initialized")
}

internal fun initializeMeiloXAppContext(context: Context) {
    meiloXHostApplicationContext = context.applicationContext
}
