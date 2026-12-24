package com.gabriel.komiunku.BackEnd.Versioning

import android.app.job.*
import android.content.ComponentName
import android.content.Context
import com.gabriel.komiunku.settings.AppSettings
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock

// ========== CALENDAR CHECKS ==========

class VersionJob : JobService() {
    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun schedule(context: Context) {
            val app = context.applicationContext
            VersionStore.register(app)
            val scheduler = app.getSystemService(JobScheduler::class.java)
            if (scheduler.getPendingJob(5821) == null) {
                scheduler.schedule(JobInfo.Builder(5821, ComponentName(app, VersionJob::class.java))
                    .setPeriodic(6L * 60 * 60 * 1000).build())
            }
            scope.launch { checkPeriods(app) }
        }

        private suspend fun checkPeriods(context: Context) {
            try {
                VersionStore.lock.withLock {
                    AppSettings.getMainFolder(context)?.let {
                        com.gabriel.komiunku.BackEnd.MergeJournal(context, it).recover()
                        VersionStore(context, it).prepare()
                    }
                }
            } catch (failure: Exception) {
                android.util.Log.w("VersionJob", "History check deferred", failure)
            }
        }
    }

    private var task: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        task = scope.launch {
            checkPeriods(applicationContext)
            if (isActive) { jobFinished(params, false) }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        task?.cancel()
        return true
    }
}
