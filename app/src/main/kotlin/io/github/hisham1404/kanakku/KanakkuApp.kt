package io.github.hisham1404.kanakku

import android.app.Application
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner

/**
 * The Application object. Android makes exactly one per app process, before any activity,
 * broadcast receiver or worker runs, so it is the place to keep app-wide objects. The manifest
 * names it with android:name.
 */
class KanakkuApp : Application() {
    /** The app's one container. `lateinit`: set in onCreate, not in the constructor, and never null after that. */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)

        // onCreate also runs when a new SMS or a scheduled job wakes the app in the background, so
        // it only talks to WorkManager here, which is quick, and never opens the database.
        container.smsSync.schedulePeriodicCatchUp()

        // ProcessLifecycleOwner reports the app as a whole: onStart runs when one of its screens
        // comes into view, that is, when you open the app, and not when it wakes in the background.
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    // Look in the inbox for anything the receiver missed while the app was closed.
                    container.smsSync.catchUp()
                }
            },
        )
    }
}

/**
 * The app's container from any Context: an activity, a receiver's context or a worker's
 * applicationContext. An extension property, so it reads `context.appContainer`.
 */
val Context.appContainer: AppContainer
    get() = (applicationContext as KanakkuApp).container
