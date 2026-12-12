package com.stepwise.app.di

import com.stepwise.app.data.StepWiseRepository
import com.stepwise.app.data.settings.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Lets non-Hilt classes (Glance widget, widget actions) reach the repository. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppEntryPoint {
    fun repository(): StepWiseRepository
    fun settings(): SettingsRepository
    fun accounts(): com.stepwise.app.data.account.AccountManager
}
