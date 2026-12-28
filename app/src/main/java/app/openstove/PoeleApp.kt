package app.openstove

import android.app.Application
import app.openstove.data.Session

class PoeleApp : Application() {
    companion object {
        lateinit var ctx: Application
            private set
    }

    override fun onCreate() {
        super.onCreate()
        ctx = this
        Session.init(this)
        app.openstove.data.Reg.load(this)
        app.openstove.data.History.init(this)
        app.openstove.data.Alerts.createChannel(this)
        if (Session.credentials != null || app.openstove.data.Trial.account(this) != null)
            app.openstove.widget.WidgetJobs.schedulePeriodic(this)
    }
}
