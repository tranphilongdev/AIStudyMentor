package com.aistudementor.mentor

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.aistudementor.R
import com.aistudementor.presentation.MainActivity
import java.time.ZonedDateTime

object StudyReminders {
    private const val CHANNEL="mentor-review"
    private const val NOTIFICATION=6201
    private fun prefs(c:Context)=c.getSharedPreferences("mentor_notification_preferences",0)
    fun enabled(c:Context,uid:String)=prefs(c).getBoolean("study_${uid}",false)
    fun hour(c:Context,uid:String)=prefs(c).getInt("hour_${uid}",19)
    fun minute(c:Context,uid:String)=prefs(c).getInt("minute_${uid}",0)
    fun hasPermission(c:Context)=Build.VERSION.SDK_INT<33||ContextCompat.checkSelfPermission(c,Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED
    private fun alarm(c:Context)=PendingIntent.getBroadcast(c,6201,Intent(c,StudyReminderReceiver::class.java).setAction("com.aistudementor.REVIEW"),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun activate(c:Context,uid:String?){
        c.getSystemService(AlarmManager::class.java).cancel(alarm(c))
        NotificationManagerCompat.from(c).cancel(NOTIFICATION)
        prefs(c).edit().putString("activeUid",uid).apply()
        if(uid!=null)schedule(c)
    }
    fun configure(c:Context,uid:String,enabled:Boolean,hour:Int=hour(c,uid),minute:Int=minute(c,uid)){
        require(hour in 0..23&&minute in 0..59)
        prefs(c).edit().putBoolean("study_${uid}",enabled).putInt("hour_${uid}",hour).putInt("minute_${uid}",minute).apply()
        activate(c,uid)
    }
    fun schedule(c:Context){
        val uid=prefs(c).getString("activeUid",null)?:return
        if(!enabled(c,uid))return
        // An inexact daily reminder needs no exact-alarm permission and works offline.
        c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,nextReminder(ZonedDateTime.now(),hour(c,uid),minute(c,uid)),alarm(c))
    }
    fun notify(c:Context,preview:Boolean=false):Boolean {
        val uid=prefs(c).getString("activeUid",null)?:return false
        if(!preview&&!enabled(c,uid))return false
        val today=ZonedDateTime.now().toLocalDate().toString()
        if(!preview&&prefs(c).getString("sent_${uid}",null)==today)return false
        if(!hasPermission(c)||!NotificationManagerCompat.from(c).areNotificationsEnabled())return false
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL,AppLanguage.getString(c, R.string.text_daily_study_reminders),NotificationManager.IMPORTANCE_DEFAULT))
        val open=PendingIntent.getActivity(c,6201,Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return try{
            NotificationManagerCompat.from(c).notify(NOTIFICATION,NotificationCompat.Builder(c,CHANNEL).setSmallIcon(R.drawable.mentor_ic_book).setContentTitle(AppLanguage.getString(c, R.string.text_time_to_review))
                .setContentText(AppLanguage.getString(c, R.string.text_take_a_few_minutes_to_review_what_you_have_learned_or_try_a_prac)).setContentIntent(open).setAutoCancel(true).build())
            if(!preview)prefs(c).edit().putString("sent_${uid}",today).apply()
            true
        }catch(_:SecurityException){false}
    }
}

class StudyReminderReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        if(intent.action=="com.aistudementor.REVIEW")StudyReminders.notify(context)
        StudyReminders.schedule(context)
    }
}
