package dev.odak

import android.app.Application
import dev.odak.core.Actions
import dev.odak.core.AppCatalog
import dev.odak.core.UsageReader
import dev.odak.data.Store
import dev.odak.data.SummaryStore

class OdakApp : Application() {
    lateinit var store: Store private set
    lateinit var actions: Actions private set
    lateinit var usage: UsageReader private set
    lateinit var catalog: AppCatalog private set
    lateinit var summaries: SummaryStore private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        store = Store(this)
        actions = Actions(store)
        usage = UsageReader(this)
        catalog = AppCatalog(this)
        summaries = SummaryStore(this, usage)
    }

    companion object {
        lateinit var instance: OdakApp private set
    }
}
