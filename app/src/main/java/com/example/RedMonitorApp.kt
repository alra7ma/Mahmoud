package com.example

import android.app.Application
import com.example.data.AppDatabase
import com.example.data.CounterRepository
import com.example.data.MonitorPreferences
import com.example.engine.AlertNotifier
import com.example.engine.VodafoneCounterFetcher

class RedMonitorApp : Application() {

    lateinit var database: AppDatabase
        private set
    lateinit var preferences: MonitorPreferences
        private set
    lateinit var repository: CounterRepository
        private set
    lateinit var fetcher: VodafoneCounterFetcher
        private set
    lateinit var notifier: AlertNotifier
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        preferences = MonitorPreferences(this)
        repository = CounterRepository(database.counterDao(), preferences)
        fetcher = VodafoneCounterFetcher(this)
        notifier = AlertNotifier(this)
    }
}
