package app.opal

import android.app.Application
import android.content.Context
import app.opal.core.data.AppCatalog
import app.opal.core.data.OpalRepository
import app.opal.core.policy.PolicyEngine
import app.opal.core.service.SessionTracker

/**
 * Manual service locator instead of Hilt.
 *
 * Why: the skeleton must build without KSP/kapt so anyone can open it in Android Studio and
 * hit Run. Every consumer takes its dependencies through constructors, so swapping in Hilt is
 * a mechanical change (add @Inject, delete this object).
 */
object AppGraph {

    lateinit var repository: OpalRepository
        private set

    lateinit var catalog: AppCatalog
        private set

    val engine: PolicyEngine = PolicyEngine()
    val sessions: SessionTracker = SessionTracker()

    private var initialised = false

    fun init(context: Context) {
        if (initialised) return
        val app = context.applicationContext
        repository = OpalRepository(app)
        catalog = AppCatalog(app)
        initialised = true
    }
}

class OpalApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
    }
}
