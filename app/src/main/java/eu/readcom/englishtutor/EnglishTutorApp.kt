package eu.readcom.englishtutor

import android.app.Application
import eu.readcom.englishtutor.data.AppDatabase
import eu.readcom.englishtutor.data.SecurePrefs
import eu.readcom.englishtutor.service.TutorSessionController

class EnglishTutorApp : Application() {

    lateinit var prefs: SecurePrefs
        private set
    lateinit var database: AppDatabase
        private set
    lateinit var sessionController: TutorSessionController
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = SecurePrefs(this)
        database = AppDatabase.getInstance(this)
        sessionController = TutorSessionController(
            context = this,
            prefs = prefs,
            db = database
        )
    }
}
