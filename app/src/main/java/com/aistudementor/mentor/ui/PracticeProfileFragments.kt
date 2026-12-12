package com.aistudementor.mentor.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.aistudementor.BuildConfig
import com.aistudementor.R
import com.aistudementor.databinding.FragmentMentorPracticeBinding
import com.aistudementor.databinding.FragmentMentorProfileBinding
import com.aistudementor.mentor.*
import com.google.android.material.snackbar.Snackbar
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class PracticeFragment:Fragment(R.layout.fragment_mentor_practice){
    private val vm:MentorViewModel by activityViewModels();private var selected="MATHEMATICS"
    override fun onViewCreated(view:View,savedInstanceState:Bundle?){val b=FragmentMentorPracticeBinding.bind(view);selected=savedInstanceState?.getString("subject")?:vm.state.value.profile?.subjects?.firstOrNull()?:selected
        chips(b.subjects,subjectNames,setOf(selected)){key,checked->if(checked)selected=key};b.generate.setOnClickListener{
            if(vm.repository.freeCloud)findNavController().navigate(R.id.mentorChat,bundleOf("initialPrompt" to getString(R.string.text_help_me_practice_ask_5_multiple_choice_questions_suited_to_my_ed, subjectNames[selected]),"subject" to selected))
            else {vm.clearQuiz();vm.createQuiz(selected)}
        }
        b.resumeQuiz.setOnClickListener{vm.resumeQuiz()}
        observe(vm){s->val answered=(s.progress["answered"] as? Number)?.toInt()?:0;val correct=(s.progress["correct"] as? Number)?.toInt()?:0;val questions=(s.progress["totalQuestions"] as? Number)?.toInt()?:0;val seconds=(s.progress["reviewSeconds"] as? Number)?.toInt()?:0
            val stats=s.progress;val average=(stats["averageScore"] as? Number)?.toDouble()?.let{String.format(java.util.Locale.getDefault(),"%.1f/10",it)}?:getString(R.string.text_no_completed_quizzes_yet)
            val subjects=(stats["subjects"] as? List<*>)?.mapNotNull{raw->(raw as? Map<*,*>)?.let{getString(R.string.text_questions, subjectNames[it["subject"]]?:getString(R.string.text_other), it["count"])}}?.joinToString("\n").orEmpty()
            b.dashboardInfo.text=getString(R.string.text_questions_asked_nquizzes_created_completed_naverage_score_nmost, questions, stats["quizCount"]?:0, stats["completedQuizCount"]?:0, average, subjects.ifBlank{getString(R.string.text_no_data_yet)}, if(s.offline)getString(R.string.text_nstatistics_saved_offline) else "")
            val badges=(stats["badges"] as? List<*>)?.mapNotNull{raw->(raw as? Map<*,*>)?.let{"${if(it["earned"]==true)"★" else "☆"} ${it["name"]}"}}?.joinToString("\n").orEmpty()
            b.rewards.text=getString(R.string.text_xp_level_nnext_level_xp_n_n10_xp_per_new_question_2_xp_per_corre, stats["xp"]?:0, stats["level"]?:1, stats["nextLevelXp"]?:100, badges)
            b.progress.text=getString(R.string.text_questions_asked_review_time_min_n, questions, seconds/60)+if(answered==0)getString(R.string.text_no_practice_results_yet) else getString(R.string.text_correct, correct, answered, correct*100/answered)
            b.generate.isEnabled=!s.busy;b.generate.text=if(s.busy)getString(R.string.text_creating_practice_quiz) else getString(R.string.text_create_practice_quiz_5_questions)
            if(vm.repository.freeCloud){
                b.generate.isEnabled=true;b.generate.text=getString(R.string.text_practice_with_ai);b.resumeQuiz.isVisible=false
                b.progress.isVisible=false;b.dashboardInfo.isVisible=false;b.statsTitle.isVisible=false
                b.rewards.isVisible=false;b.rewardsTitle.isVisible=false
                b.quiz.removeAllViews();b.quiz.empty(getString(R.string.text_review_one_question_at_a_time),getString(R.string.text_choose_a_subject_to_begin_ai_will_ask_a_question_wait_for_your_a));return@observe
            }
            b.quiz.removeAllViews();val q=s.quiz
            if(q==null){b.quiz.empty(getString(R.string.text_practice_what_you_have_learned),getString(R.string.text_ask_a_few_questions_in_a_subject_first_then_create_a_quiz_each_n));return@observe}
            val questionsList=q["questions"] as? List<*>?:emptyList<Any>();val answers=q["answers"] as? Map<*,*>?:emptyMap<Any,Any>()
            questionsList.forEachIndexed{index,raw->val item=raw as? Map<*,*>?:return@forEachIndexed;val options=item["options"] as? List<*>?:return@forEachIndexed;val answer=answers[index.toString()] as? Map<*,*>
                b.quiz.label(getString(R.string.text_question, index+1, item["prompt"]),true)
                options.forEachIndexed{choice,value->b.quiz.action("${('A'.code+choice).toChar()}. ${value}"){if(answer==null&&!s.busy)vm.answerQuiz(index,choice)};b.quiz.getChildAt(b.quiz.childCount-1).isEnabled=answer==null&&!s.busy}
                answer?.let{b.quiz.label(if(it["correct"]==true)getString(R.string.text_correct_alt) else getString(R.string.text_not_quite_read_the_explanation),true);b.quiz.label(it["explanation"]?.toString().orEmpty())}
            }
            if((q["answered"] as? Number)?.toInt()==questionsList.size)b.quiz.label(getString(R.string.text_complete_correct, q["correct"], q["answered"]),true)
        }
    }
    override fun onSaveInstanceState(out:Bundle){out.putString("subject",selected);super.onSaveInstanceState(out)}
}
class ProfileFragment:Fragment(R.layout.fragment_mentor_profile){
    private val vm:MentorViewModel by activityViewModels()
    private var reminders=false
    private val permission=registerForActivityResult(ActivityResultContracts.RequestPermission()){granted->if(granted){StudyReminders.schedule(requireContext());registerPush()}else view?.let{Snackbar.make(it,getString(R.string.text_reminder_permission_is_not_granted_you_can_still_read_your_in_ap),Snackbar.LENGTH_LONG).show()}}
    override fun onViewCreated(view:View,savedInstanceState:Bundle?){val b=FragmentMentorProfileBinding.bind(view)
        bindLanguageButton(b.language)
        b.appVersion.text=getString(R.string.version,BuildConfig.VERSION_NAME)
        val prefs=requireContext().getSharedPreferences("mentor_notification_preferences",0);val preferenceKey="study_${vm.state.value.uid}";reminders=prefs.getBoolean(preferenceKey,false);b.reminders.isChecked=reminders
        fun showTime(){val owner=vm.state.value.uid?:return;b.reminderTime.text=String.format(java.util.Locale.getDefault(),getString(R.string.text_reminder_time_tap_to_change),StudyReminders.hour(requireContext(),owner),StudyReminders.minute(requireContext(),owner))}
        showTime()
        b.reminders.text=getString(R.string.text_daily_reminders_on_this_device)
        b.reminders.setOnCheckedChangeListener{_,checked->reminders=checked;val owner=vm.state.value.uid?:return@setOnCheckedChangeListener;StudyReminders.configure(requireContext(),owner,checked);if(checked&&!StudyReminders.hasPermission(requireContext())&&Build.VERSION.SDK_INT>=33)permission.launch(Manifest.permission.POST_NOTIFICATIONS)else if(!BuildConfig.USE_EMULATORS)registerPush()}
        b.reminderTime.setOnClickListener{val owner=vm.state.value.uid?:return@setOnClickListener;android.app.TimePickerDialog(requireContext(),{_,h,m->StudyReminders.configure(requireContext(),owner,reminders,h,m);showTime()},StudyReminders.hour(requireContext(),owner),StudyReminders.minute(requireContext(),owner),true).show()}
        b.previewReminder.setOnClickListener{if(!StudyReminders.notify(requireContext(),true))Snackbar.make(view,getString(R.string.text_allow_notifications_and_enable_the_reminder_channel_in_android_s),Snackbar.LENGTH_LONG).show()else Snackbar.make(view,getString(R.string.text_test_notification_created_on_this_device),Snackbar.LENGTH_SHORT).show()}
        b.push.setOnClickListener{if(Build.VERSION.SDK_INT>=33)permission.launch(Manifest.permission.POST_NOTIFICATIONS)else registerPush()}
        if(vm.repository.freeCloud){b.notifications.isVisible=false;b.push.text=getString(R.string.text_allow_reminders_on_this_device)}
        b.edit.setOnClickListener{findNavController().navigate(R.id.mentorOnboarding)};b.refresh.setOnClickListener{vm.refresh()};b.notifications.setOnClickListener{vm.loadInbox()};b.logout.setOnClickListener{
            b.logout.isEnabled=false
            val owner=vm.state.value.uid
            viewLifecycleOwner.lifecycleScope.launch{runCatching{vm.repository.call("unregisterDevice",mapOf("deviceId" to deviceId()),expectedUid=owner)};if(vm.repository.uid==owner)vm.logout()}
        }
        observe(vm){s->val p=s.profile;b.summary.text="${p?.displayName?.takeIf{it.isNotBlank()}?:getString(R.string.text_student)}\n${levelNames[p?.educationLevel]?:""} · ${styleNames[p?.explanationStyle]?:""}\n${p?.subjects?.mapNotNull{subjectNames[it]}?.joinToString(" · ")?:""}"
            b.inbox.removeAllViews();s.inbox.forEach{item->b.inbox.action((if(item["readAt"]==null)"● " else "")+item["title"],item["body"]?.toString().orEmpty()){vm.markRead(item["id"].toString())}}
        }
    }
    private fun deviceId()=Settings.Secure.getString(requireContext().contentResolver,Settings.Secure.ANDROID_ID)?:"mentor-device"
    private fun registerPush(){if(vm.repository.freeCloud){StudyReminders.schedule(requireContext());return};if(BuildConfig.USE_EMULATORS){view?.let{Snackbar.make(it,getString(R.string.text_push_notifications_require_a_configured_cloud_project_and_device),Snackbar.LENGTH_LONG).show()};return};val owner=vm.state.value.uid?:return
        viewLifecycleOwner.lifecycleScope.launch{try{val token=FirebaseMessaging.getInstance().token.await();vm.repository.call("registerDevice",mapOf("deviceId" to deviceId(),"token" to token,"studyReminders" to reminders),expectedUid=owner);view?.let{Snackbar.make(it,getString(R.string.text_notification_preferences_updated),Snackbar.LENGTH_SHORT).show()}}catch(_:Exception){view?.let{Snackbar.make(it,getString(R.string.text_unable_to_register_push_notifications_the_inbox_still_works),Snackbar.LENGTH_LONG).show()}}}
    }
}
