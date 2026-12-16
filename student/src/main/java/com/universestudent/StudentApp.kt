package com.universestudent

import android.app.Application
import com.universestudent.focus.FocusTimer
import com.universestudent.i18n.I18n
import com.universestudent.student.StudentScheduler
import com.universestudent.student.StudentStore
import com.universestudent.util.Notify

class StudentApp : Application() {
    override fun onCreate() {
        super.onCreate()
        I18n.init(this)
        StudentStore.init(this)
        Notify.ensureChannels(this)
        FocusTimer.restore(this)
        StudentScheduler.rescheduleAll(this)
    }
}
