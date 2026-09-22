package com.kimi.polishlessonapp

import android.app.Application
import android.util.Log
import com.kimi.polishlessonapp.data.local.AppDatabase
import com.kimi.polishlessonapp.initializer.InstallStatus
import com.kimi.polishlessonapp.initializer.RepositoryInitializer
import com.kimi.polishlessonapp.packs.PackInstaller
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PolishLessonApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CoroutineScope(
            Dispatchers.IO + CoroutineExceptionHandler { _, error ->
                Log.e(TAG, "bundled pack install failed", error)
                InstallStatus.report(error.message ?: "bundled pack install failed")
            },
        ).launch {
            val database = AppDatabase.get(applicationContext)
            val initializer = RepositoryInitializer.fromAssets(
                assetManager = assets,
                installer = PackInstaller(database),
                contentDao = database.contentDao(),
            )
            runCatching { initializer.ensureBundledPacks() }
                .onFailure { error ->
                    Log.e(TAG, "bundled pack install failed", error)
                    InstallStatus.report(error.message ?: "bundled pack install failed")
                }
                .onSuccess { InstallStatus.clear() }
        }
    }

    private companion object {
        const val TAG = "PolishLessonApp"
    }
}
