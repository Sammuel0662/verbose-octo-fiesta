package app.scenebox

import android.app.Application
import app.scenebox.core.CrashLog

/**
 * 只做一件事：接住未捕获异常，写本地文件，然后交回系统默认处理。
 */
class SceneBoxApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { CrashLog.record(this, thread, throwable) }
            previous?.uncaughtException(thread, throwable) ?: run {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(1)
            }
        }
    }
}
