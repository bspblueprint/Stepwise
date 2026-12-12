package com.stepwise.app.data.db

import android.content.Context
import androidx.room.Room
import com.stepwise.app.data.account.AccountManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One Room database file per user ("stepwise_<userId>.db"). The database for the signed-in
 * user is opened on first use. Switching user restarts the app process, so screens never
 * keep reading the previous user's database.
 */
@Singleton
class DatabaseHolder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accounts: AccountManager,
) {
    private var openFor: String? = null
    private var database: StepWiseDatabase? = null

    @Synchronized
    fun db(): StepWiseDatabase {
        val userId = accounts.activeUserId ?: GUEST
        val current = database
        if (current != null && openFor == userId) return current
        current?.close()
        val opened = Room.databaseBuilder(context, StepWiseDatabase::class.java, fileName(userId))
            .addMigrations(StepWiseDatabase.MIGRATION_1_2)
            .build()
        database = opened
        openFor = userId
        return opened
    }

    /** Deletes a user's database file. Closes it first if it's open. */
    @Synchronized
    fun deleteFor(userId: String) {
        if (openFor == userId) {
            database?.close()
            database = null
            openFor = null
        }
        context.deleteDatabase(fileName(userId))
    }

    companion object {
        private const val GUEST = "guest"
        fun fileName(userId: String) = "stepwise_$userId.db"
    }
}
