package org.freefsm.android

import android.app.Application
import org.freefsm.android.storage.SyncCoordinator

open class FreeFsmApplication : Application() {
    internal val sync by lazy { SyncCoordinator(this) }
}
