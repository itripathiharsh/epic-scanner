package com.epicscanner.offline

import android.app.Application
import android.content.Context
import com.epicscanner.offline.data.db.EpicDatabaseHelper
import com.epicscanner.offline.data.db.EpicRepository
import com.epicscanner.offline.data.db.SheetWorkspaceDatabaseHelper
import com.epicscanner.offline.data.db.SqliteEpicRepository
import com.epicscanner.offline.data.sheets.RegionPdfImporter
import com.epicscanner.offline.data.update.AppUpdateManager
import com.epicscanner.offline.data.update.GitHubAppUpdateManager

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val databaseHelper: EpicDatabaseHelper by lazy {
        EpicDatabaseHelper(appContext)
    }

    val workspaceDatabaseHelper: SheetWorkspaceDatabaseHelper by lazy {
        SheetWorkspaceDatabaseHelper(appContext, databaseHelper)
    }

    val repository: EpicRepository by lazy {
        SqliteEpicRepository(databaseHelper, workspaceDatabaseHelper)
    }

    val pdfImporter: RegionPdfImporter by lazy {
        RegionPdfImporter(appContext)
    }

    val updateManager: AppUpdateManager by lazy {
        GitHubAppUpdateManager(appContext)
    }
}

class EpicScannerApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
