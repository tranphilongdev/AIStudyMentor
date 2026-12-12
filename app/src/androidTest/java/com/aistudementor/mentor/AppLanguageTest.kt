package com.aistudementor.mentor

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.aistudementor.R
import com.aistudementor.presentation.MainActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppLanguageTest {
    @Test fun toolbarPickerIsVisibleAndSwitchesBothLanguages(){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val previous=AppLanguage.current(instrumentation.targetContext)
        ActivityScenario.launch(MainActivity::class.java).use{scenario->
            try{
                for((language,label,home)in listOf(Triple("en","English","Home"),Triple("vi","Tiếng Việt","Trang chủ"))){
                    onView(withId(R.id.actionLanguage)).check(matches(isDisplayed())).perform(click())
                    onView(withText(label)).inRoot(isDialog()).perform(click())
                    instrumentation.waitForIdleSync()
                    scenario.onActivity{activity->
                        assertEquals(language,AppLanguage.current(activity))
                        assertEquals(home,activity.getString(R.string.mentor_1))
                    }
                    onView(withId(R.id.actionLanguage)).check(matches(isDisplayed()))
                }
            }finally{scenario.onActivity{AppLanguage.select(it,previous)}}
        }
    }

    @Test fun switchingLanguagesUpdatesScreensBackgroundMessagesAndSurvivesRecreation(){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val previous=AppLanguage.current(context)
        ActivityScenario.launch(MainActivity::class.java).use{scenario->
            try{
                for((language,home,subject)in listOf(Triple("en","Home","Mathematics"),Triple("vi","Trang chủ","Toán"),Triple("en","Home","Mathematics"))){
                    scenario.onActivity{AppLanguage.select(it,language)}
                    instrumentation.waitForIdleSync()
                    scenario.onActivity{activity->
                        assertEquals(home,activity.getString(R.string.mentor_1))
                        assertEquals(subject,localizedSubjects(activity)["MATHEMATICS"])
                        // ViewModels and reminder receivers receive an application context.
                        assertEquals(home,AppLanguage.getString(activity.application,R.string.mentor_1))
                        assertEquals(home,AppLanguage.getString(instrumentation.context,R.string.mentor_1))
                        assertEquals(language,AppLanguage.current(activity.application))
                        assertEquals(language,activity.getSharedPreferences("mentor_language",0).getString("language",null))
                    }
                    scenario.recreate()
                    scenario.onActivity{assertEquals(home,it.getString(R.string.mentor_1))}
                }
            }finally{scenario.onActivity{AppLanguage.select(it,previous)}}
        }
    }

    @Test fun localizedFormatsPreserveCountsPercentAndReminderTime(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        for(language in AppLanguage.supported){
            val configuration=android.content.res.Configuration(context.resources.configuration).apply{setLocale(java.util.Locale.forLanguageTag(language))}
            val localized=context.createConfigurationContext(configuration)
            assertTrue(localized.getString(R.string.text_correct,3,5,60).contains("60%"))
            assertTrue(localized.getString(R.string.text_reminder_time_tap_to_change,7,5).contains("07:05"))
            assertTrue(localized.getString(R.string.text_questions_asked_nquizzes_created_completed_naverage_score_nmost,12,2,1,"8/10","Math","").contains("12"))
        }
    }
}
