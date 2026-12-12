package com.aistudementor.mentor.ui

import android.os.Bundle
import android.view.View
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ImageView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.aistudementor.R
import com.aistudementor.databinding.FragmentMentorChatBinding
import com.aistudementor.mentor.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class ChatFragment:Fragment(R.layout.fragment_mentor_chat){
    private val vm:ChatViewModel by viewModels()
    private val imageLoads=Semaphore(2)
    private suspend fun imageBitmap(owner:String,id:String)=imageLoads.withPermit{
        val bytes=vm.repository.image(owner,id)?:return@withPermit null
        withContext(Dispatchers.Default){android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,android.graphics.BitmapFactory.Options().apply{inSampleSize=4})}
    }
    private val picker=registerForActivityResult(ActivityResultContracts.PickVisualMedia()){uri->uri?.let{vm.pick(it)}}
    override fun onViewCreated(view:View,savedInstanceState:Bundle?){
        val b=FragmentMentorChatBinding.bind(view)
        val answerRenderer=AssistantMessageRenderer(requireContext())
        var rendered:Pair<List<ChatMessage>,Boolean>?=null
        var previewId:String?=null
        var showHistory=false
        b.question.doAfterTextChanged{if(it.toString()!=vm.state.value.draft)vm.draft(it.toString())}
        b.send.setOnClickListener{vm.send()};b.retry.setOnClickListener{vm.send(true)}
        b.attach.setOnClickListener{picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))}
        b.removeImage.setOnClickListener{vm.removeImage()};b.newChat.setOnClickListener{vm.newChat()}
        b.history.setOnClickListener{showHistory=true;vm.history()}
        b.server.setOnClickListener{
            val input=TextInputEditText(requireContext()).apply{setText(vm.state.value.serverUrl);inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI;setPadding(24.dp,12.dp,24.dp,12.dp)}
            MaterialAlertDialogBuilder(requireContext()).setTitle(getString(R.string.text_ai_connection)).setMessage(getString(R.string.text_address_of_the_server_that_processes_your_questions_and_images)).setView(input).setPositiveButton(getString(R.string.text_save)){_,_->vm.url(input.text.toString())}.setNegativeButton(getString(R.string.text_close),null).show()
        }
        if(arguments?.getBoolean("pickImage")==true&&savedInstanceState==null)picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        viewLifecycleOwner.lifecycleScope.launch{viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED){vm.state.collect{s->
            b.send.isEnabled=s.owner!=null&&!s.busy&&!s.loading&&(s.draft.isNotBlank()||s.imageId!=null);b.attach.isEnabled=s.owner!=null&&!s.busy&&!s.loading;b.newChat.isEnabled=!s.busy&&!s.loading;b.server.isEnabled=!s.busy;b.question.isEnabled=!s.busy
            b.send.text=if(s.busy)getString(R.string.text_sending) else getString(R.string.text_send)
            b.retry.isVisible=s.messages.lastOrNull()?.status=="failed"&&!s.busy;b.retry.isEnabled=!s.loading
            b.removeImage.isEnabled=!s.busy;b.status.text=if(s.loading)getString(R.string.text_loading_conversation) else s.status;b.status.isVisible=b.status.text.isNotBlank()
            if(b.question.text.toString()!=s.draft){b.question.setText(s.draft);b.question.setSelection(s.draft.length)}
            if(showHistory&&s.historyLoaded){showHistory=false;MaterialAlertDialogBuilder(requireContext()).setTitle(getString(R.string.text_chat_history)).apply{if(s.history.isEmpty())setMessage(getString(R.string.text_you_have_no_conversations_yet))else setItems(s.history.map{it.title.ifBlank{getString(R.string.text_image_question)}}.toTypedArray()){_,index->vm.open(s.history[index].id)}}.setNegativeButton(getString(R.string.text_close),null).show()}
            if(previewId!=s.imageId){previewId=s.imageId;b.imagePanel.isVisible=s.imageId!=null;b.preview.setImageDrawable(null);val imageId=s.imageId;val owner=s.owner;if(imageId!=null&&owner!=null)viewLifecycleOwner.lifecycleScope.launch{val bitmap=imageBitmap(owner,imageId);if(bitmap!=null&&previewId==imageId&&vm.state.value.owner==owner)b.preview.setImageBitmap(bitmap)}}
            val snapshot=s.messages to s.busy
            if(rendered!=snapshot){rendered=snapshot;b.messages.removeAllViews()
                if(s.messages.isEmpty())b.messages.empty(getString(R.string.text_what_would_you_like_to_understand_today),getString(R.string.text_type_a_question_or_attach_an_image_then_keep_exploring_with_ai_i))
                if(s.messages.size>100)b.messages.label(getString(R.string.text_showing_the_100_most_recent_messages))
                s.messages.takeLast(100).forEach{m->
                    val row=LinearLayout(requireContext()).apply{orientation=LinearLayout.HORIZONTAL;gravity=if(m.role=="user")Gravity.END else Gravity.START;layoutParams=LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=14.dp}}
                    val bubble=LinearLayout(requireContext()).apply{orientation=LinearLayout.VERTICAL;setPadding(16.dp,12.dp,16.dp,12.dp);background=requireContext().getDrawable(R.drawable.mentor_soft_panel);layoutParams=LinearLayout.LayoutParams(-2,-2).apply{if(m.role=="user")leftMargin=32.dp else rightMargin=32.dp}}
                    bubble.addView(TextView(requireContext()).apply{text=if(m.role=="user")getString(R.string.text_you) else "AI Study Mentor";textSize=13f;setTextColor(requireContext().getColor(R.color.mentor_primary))})
                    if(m.hasImage){val image=ImageView(requireContext()).apply{layoutParams=LinearLayout.LayoutParams(200.dp,150.dp);scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription=getString(R.string.text_question_image_in_this_conversation)};bubble.addView(image);bubble.addView(TextView(requireContext()).apply{text=if(m.imageId==null)getString(R.string.text_previously_sent_image) else getString(R.string.text_question_image);textSize=12f})
                        val owner=s.owner;val imageId=m.imageId;if(owner!=null&&imageId!=null)viewLifecycleOwner.lifecycleScope.launch{val bitmap=imageBitmap(owner,imageId);if(bitmap!=null&&vm.state.value.owner==owner)image.setImageBitmap(bitmap)}
                    }
                    if(m.text.isNotBlank())bubble.addView(TextView(requireContext()).apply{
                        textSize=16f;maxWidth=((resources.displayMetrics.widthPixels/resources.displayMetrics.density).toInt()-96).coerceIn(160,320).dp
                        setTextColor(requireContext().getColor(R.color.mentor_ink));setTextIsSelectable(true);setPadding(0,6.dp,0,0)
                        if(m.role=="assistant")answerRenderer.bind(this,m.text)else text=m.text
                    })
                    if(m.status=="failed")bubble.addView(TextView(requireContext()).apply{text=getString(R.string.text_not_sent, m.error.orEmpty());textSize=14f;setTextColor(requireContext().getColor(R.color.mentor_primary))})
                    row.addView(bubble);b.messages.addView(row)
                }
                b.scroll.post{b.scroll.fullScroll(View.FOCUS_DOWN)}
            }
            s.error?.let{Snackbar.make(b.root,it,Snackbar.LENGTH_LONG).setAction(getString(R.string.text_close)){}.show();vm.clearError()}
        }}}
    }
}

