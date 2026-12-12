package com.aistudementor.mentor.ui

import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.aistudementor.R
import com.aistudementor.databinding.*
import com.aistudementor.mentor.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.UUID

class HomeFragment:Fragment(R.layout.fragment_mentor_home){
    private val vm:MentorViewModel by activityViewModels()
    override fun onViewCreated(view:View,savedInstanceState:Bundle?){val b=FragmentMentorHomeBinding.bind(view)
        b.ask.backgroundTintList=android.content.res.ColorStateList.valueOf(requireContext().getColor(R.color.mentor_white));b.ask.setTextColor(requireContext().getColor(R.color.mentor_primary))
        b.ask.text=getString(R.string.text_chat_with_ai);b.imageQuestion.isVisible=true;b.imageQuestion.text=getString(R.string.text_ask_ai_with_an_image)
        b.ask.setOnClickListener{findNavController().navigate(R.id.mentorChat)};b.imageQuestion.setOnClickListener{findNavController().navigate(R.id.mentorChat,bundleOf("pickImage" to true))};b.library.setOnClickListener{findNavController().navigate(R.id.mentorLibrary)}
        observe(vm){s->b.quota.isVisible=!vm.repository.freeCloud;b.quota.text=s.quota?.let{getString(R.string.text_requests_left_resets_at, it.remaining, it.limit, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.resetAt)))}?:getString(R.string.text_requests_today);b.offline.isVisible=s.offline
            chips(b.subjects,subjectNames.filterKeys{it in (s.profile?.subjects?:emptyList())},emptySet()){key,checked->if(checked){vm.subject=key;findNavController().navigate(R.id.mentorChat,bundleOf("initialPrompt" to getString(R.string.text_i_would_like_to_ask_about, subjectNames[key]),"subject" to key))}}
            b.recent.removeAllViews();if(s.items.isEmpty())b.recent.empty(getString(R.string.text_start_with_your_first_question),getString(R.string.text_your_questions_and_solutions_will_be_saved_here))else s.items.take(3).forEach{item->b.recent.action(item.text.ifBlank{getString(R.string.text_image_question)},subjectNames[item.subject]?:getString(R.string.text_other)){findNavController().navigate(R.id.mentorDetail,bundleOf("questionId" to item.id))}}
        }
    }
}
class AskFragment:Fragment(R.layout.fragment_mentor_ask){
    private val vm:MentorViewModel by activityViewModels()
    private val picker=registerForActivityResult(ActivityResultContracts.PickVisualMedia()){uri->uri?.let{vm.selectImage(it)}}
    override fun onViewCreated(view:View,savedInstanceState:Bundle?){val b=FragmentMentorAskBinding.bind(view)
        b.question.setText(vm.draft);b.question.doAfterTextChanged{vm.draft=it.toString()}
        fun renderSubjects(){val preferred=(vm.state.value.profile?.subjects?.take(3)?:listOf("MATHEMATICS","PHYSICS","COMPUTER_SCIENCE")).toSet()+listOfNotNull(vm.subject);chips(b.subjects,subjectNames.filterKeys{it in preferred}+mapOf("SELECT_OTHER" to getString(R.string.text_another_subject)),vm.subject?.let{setOf(it)}?:emptySet()){key,checked->if(key=="SELECT_OTHER"){if(checked)com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext()).setTitle(getString(R.string.text_choose_a_subject)).setItems(subjectNames.values.toTypedArray()){_,index->vm.subject=subjectNames.keys.elementAt(index);renderSubjects()}.setOnCancelListener{renderSubjects()}.show()}else vm.subject=if(checked)key else null}}
        renderSubjects()
        b.attach.setOnClickListener{picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))};b.remove.setOnClickListener{vm.removeImage()}
        b.send.setOnClickListener{vm.submit(arguments?.getString("parentId"),arguments?.getString("mode")?:"answer")}
        b.checkRequest.setOnClickListener{vm.checkRequest()}
        if(vm.repository.freeCloud){b.send.text=getString(R.string.text_save_question_to_firebase);b.attach.isVisible=false;b.remove.isVisible=false}
        observe(vm){b.checkRequest.isVisible=it.request?.status in listOf("pending","processing","waiting_network");if(vm.repository.freeCloud){b.status.text=getString(R.string.text_save_a_question_note_to_the_cloud_an_ai_solution_has_not_been_ge);b.send.text=getString(R.string.text_save_question_to_firebase)}}
        if(arguments?.getBoolean("pickImage")==true&&savedInstanceState==null)picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        viewLifecycleOwner.lifecycleScope.launch{viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED){vm.imageBytes.collect{bytes->val has=bytes?.isNotEmpty()==true;b.preview.isVisible=has;b.remove.isVisible=has;if(has){val bitmap=withContext(Dispatchers.Default){android.graphics.BitmapFactory.decodeByteArray(bytes!!,0,bytes.size)};b.preview.setImageBitmap(bitmap)}else b.preview.setImageDrawable(null)}}}
        observe(vm){s->b.send.isEnabled=!s.busy;b.question.isEnabled=!s.busy;b.attach.isEnabled=!s.busy;b.remove.isEnabled=!s.busy;b.style.text=getString(R.string.text_explanation_style, styleNames[s.profile?.explanationStyle]?:getString(R.string.text_step_by_step));b.status.text=if(vm.repository.freeCloud)getString(R.string.text_save_a_question_note_to_the_cloud_an_ai_solution_has_not_been_ge) else when(s.request?.status){"pending"->getString(R.string.text_question_received_preparing);"processing"->getString(R.string.text_ai_is_analyzing_your_question_and_creating_a_solution);"failed"->getString(R.string.text_this_request_is_incomplete_check_the_notification_before_resendi);else->if(s.busy)getString(R.string.text_sending_question) else getString(R.string.text_send_an_image_text_or_both)}
            if(s.request?.status=="succeeded"&&s.request.kind=="answer"){val id=s.request.id;vm.clearCompletedRequest();findNavController().navigate(R.id.mentorDetail,bundleOf("questionId" to id))}
        }
    }
}
class LibraryFragment:Fragment(R.layout.fragment_mentor_library){
    private val vm:MentorViewModel by activityViewModels()
    private var filter=LibraryFilter()
    override fun onViewCreated(view:View,savedInstanceState:Bundle?){
        val b=FragmentMentorLibraryBinding.bind(view)
        filter=LibraryFilter(savedInstanceState?.getString("query").orEmpty(),savedInstanceState?.getString("subject"),savedInstanceState?.getBoolean("bookmarked")?:false)
        fun render(s:MentorState){
            val items=filter.apply(s.items);b.items.removeAllViews()
            if(items.isEmpty())b.items.empty(if(s.items.isEmpty())getString(R.string.text_your_library_is_empty)else getString(R.string.text_no_questions_found),getString(if(s.items.isEmpty())R.string.library_auto_saved else R.string.text_searching_downloaded_content_change_the_filters_or_load_more))
            items.forEach{item->b.items.action((if(item.bookmarked)"★ " else "")+item.text.ifBlank{getString(R.string.text_image_question)},"${subjectNames[item.subject]?:getString(R.string.text_other)} · ${DateFormat.getDateInstance().format(Date(item.createdAt))}"){findNavController().navigate(R.id.mentorDetail,bundleOf("questionId" to item.id))}}
            b.scope.text=when{ s.syncing->getString(R.string.text_expanding_search_to_your_full_history);s.offline->getString(R.string.text_offline_searching_saved_questions,s.items.size);s.historyComplete->getString(R.string.text_searching_all_synced_questions,s.items.size);else->getString(R.string.text_enter_a_keyword_to_search_your_full_history_or_download_everythi)}
            b.loadMore.isVisible=s.hasMore&&!s.offline;b.loadMore.isEnabled=!s.busy&&!s.syncing
            b.syncAll.isEnabled=!s.syncing;b.cancelSync.isVisible=s.syncing;b.syncStatus.text=s.syncMessage
        }
        var updatingChips=false
        chips(b.filters,linkedMapOf("SAVED" to getString(R.string.text_saved))+subjectNames,buildSet{if(filter.bookmarked)add("SAVED");filter.subject?.let{add(it)}},false){key,checked->
            if(!updatingChips){
                filter=if(key=="SAVED")filter.copy(bookmarked=checked)else filter.copy(subject=if(checked)key else if(filter.subject==key)null else filter.subject)
                updatingChips=true
                for(index in 0 until b.filters.childCount){
                    val chip=b.filters.getChildAt(index) as com.google.android.material.chip.Chip
                    chip.isChecked=if(chip.tag=="SAVED")filter.bookmarked else chip.tag==filter.subject
                }
                updatingChips=false;render(vm.state.value)
            }
        }
        b.search.setText(filter.query)
        b.search.doAfterTextChanged{filter=filter.copy(query=it.toString());render(vm.state.value)}
        b.syncAll.setOnClickListener{vm.syncHistory(true)};b.cancelSync.setOnClickListener{vm.cancelSync()}
        b.loadMore.setOnClickListener{vm.loadMore()};b.ask.setOnClickListener{findNavController().navigate(R.id.mentorChat)}
        observe(vm){render(it)}
    }
    override fun onResume(){super.onResume();vm.syncHistory()}
    override fun onSaveInstanceState(out:Bundle){out.putString("query",filter.query);out.putString("subject",filter.subject);out.putBoolean("bookmarked",filter.bookmarked);super.onSaveInstanceState(out)}
}
class DetailFragment:Fragment(R.layout.fragment_mentor_detail){
    private val vm:MentorViewModel by activityViewModels()
    override fun onViewCreated(view:View,savedInstanceState:Bundle?){val b=FragmentMentorDetailBinding.bind(view);val id=arguments?.getString("questionId")?:return;val reviewOwner=vm.state.value.uid?:return;vm.openDetail(id)
        var imageLoaded=false
        val answerRenderer=AssistantMessageRenderer(requireContext())
        observe(vm){s->val item=s.detail?.takeIf{it.id==id}?:return@observe;b.question.text=item.text.ifBlank{getString(R.string.text_image_question)};b.metadata.text="${subjectNames[item.subject]?:getString(R.string.text_other)} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(Date(item.createdAt))}"
            b.solution.removeAllViews();val sol=item.solution
            if(sol["needsClarification"]==true)b.solution.label(sol["clarification"]?.toString()?:getString(R.string.text_please_provide_a_clearer_question),true)
            b.solution.label(getString(if(item.source=="user_note")R.string.library_note_heading else R.string.text_solution),true)
            val answer=sol["answer"]?.toString().takeUnless{it.isNullOrBlank()}?:getString(R.string.text_your_note_choose_a_simpler_explanation_or_another_approach_to_as)
            b.solution.label(answer)
            if(item.source=="chat_transcript")answerRenderer.bind(b.solution.getChildAt(b.solution.childCount-1) as android.widget.TextView,answer)
            listOf("steps" to getString(R.string.text_solution_steps),"formulas" to getString(R.string.text_formulas),"concepts" to getString(R.string.text_concepts),"keyPoints" to getString(R.string.text_key_points),"commonMistakes" to getString(R.string.text_common_mistakes),"alternativeApproaches" to getString(R.string.text_other_approaches),"followUpQuestions" to getString(R.string.text_practice_more)).forEach{(key,label)->(sol[key] as? List<*>)?.takeIf{it.isNotEmpty()}?.let{values->b.solution.label(label,true);values.forEachIndexed{index,value->b.solution.label("${index+1}. ${value}")}}}
            b.bookmark.text=if(item.bookmarked)getString(R.string.text_remove_bookmark) else getString(R.string.text_bookmark);b.bookmark.setOnClickListener{vm.bookmark(item)}
            b.changeSubject.isVisible=vm.repository.freeCloud
            b.changeSubject.setOnClickListener{com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.library_change_subject).setSingleChoiceItems(subjectNames.values.toTypedArray(),subjectNames.keys.indexOf(item.subject)){dialog,index->dialog.dismiss();vm.changeLibrarySubject(item,subjectNames.keys.elementAt(index))}.setNegativeButton(R.string.cancel,null).show()}
            fun improve(mode:String){val instruction=if(mode=="simplify")getString(R.string.text_please_explain_this_question_more_simply) else getString(R.string.text_please_show_another_approach_to_this_question);findNavController().navigate(R.id.mentorChat,bundleOf("initialPrompt" to "${instruction}\n\n${item.text}".take(8000),"subject" to item.subject))}
            b.simplify.setOnClickListener{improve("simplify")};b.alternative.setOnClickListener{improve("alternative")}
            if(!imageLoaded&&item.hasImage){imageLoaded=true;val owner=s.uid?:return@observe;viewLifecycleOwner.lifecycleScope.launch{val bytes=vm.repository.image(owner,item);if(vm.repository.uid!=owner)return@launch;if(bytes!=null){val bmp=withContext(Dispatchers.Default){android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size)};b.preview.isVisible=true;b.preview.setImageBitmap(bmp)}else b.solution.label(getString(R.string.library_image_unavailable))}}
        }
        viewLifecycleOwner.lifecycleScope.launch{viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED){val session=UUID.randomUUID().toString();var seq=0;while(true){runCatching{vm.repository.call("recordReview",mapOf("sessionId" to session,"questionId" to id,"sequence" to ++seq),expectedUid=reviewOwner)};delay(15_000)}}}
    }
}
