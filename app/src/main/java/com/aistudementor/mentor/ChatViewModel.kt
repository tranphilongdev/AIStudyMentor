package com.aistudementor.mentor

import com.aistudementor.R
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class ChatViewModel(app:Application,private val saved:SavedStateHandle):AndroidViewModel(app){
    private fun text(id:Int,vararg args:Any?)=AppLanguage.getString(getApplication(),id,*args)
    val repository=ChatRepository(app)
    private val mutable=MutableStateFlow(ChatState(serverUrl=repository.serverUrl))
    val state=mutable.asStateFlow()
    private var job:Job?=null
    private val listener=FirebaseAuth.AuthStateListener{auth->
        val uid=auth.currentUser?.uid
        if(uid!=mutable.value.owner){job?.cancel();mutable.value=ChatState(owner=uid,serverUrl=repository.serverUrl,loading=uid!=null);if(saved.get<String>("uid")!=uid){saved["draft"]="";saved["imageId"]=null;saved["conversationId"]=null};saved["uid"]=uid
            if(uid!=null)viewModelScope.launch{
                val prompt=saved.get<String>("initialPrompt")?.takeIf{saved.get<Boolean>("initialPromptApplied")!=true}
                val id=if(prompt!=null)UUID.randomUUID().toString()else saved.get<String>("conversationId")?:repository.lastId(uid)?:UUID.randomUUID().toString()
                if(repository.firebase.uid==uid){
                    saved["conversationId"]=id
                    if(prompt!=null){saved["draft"]=prompt;saved["initialPromptApplied"]=true}
                    val messages=repository.loadLocal(uid,id).map{if(it.status=="sending")it.copy(status="failed",error=text(R.string.text_sending_was_interrupted_you_can_try_again))else it};repository.requireOwner(uid)
                    mutable.update{it.copy(conversationId=id,messages=messages,loading=false,draft=saved["draft"]?:"",imageId=saved["imageId"])}
                }
            }
        }
    }
    init{repository.firebase.auth.addAuthStateListener(listener)}
    fun draft(text:String){saved["draft"]=text;mutable.update{it.copy(draft=text)}}
    fun url(value:String){try{repository.serverUrl=value;mutable.update{it.copy(serverUrl=repository.serverUrl,error=null)}}catch(e:Exception){mutable.update{it.copy(error=e.message)}}}
    fun clearError(){mutable.update{it.copy(error=null)}}
    fun removeImage(){saved["imageId"]=null;mutable.update{it.copy(imageId=null)}}
    fun pick(uri:Uri){if(mutable.value.busy)return;val uid=mutable.value.owner?:return;viewModelScope.launch{try{val bytes=ImageProcessor.read(getApplication(),uri);val id=UUID.randomUUID().toString();repository.saveImage(uid,id,bytes);if(repository.firebase.uid==uid){saved["imageId"]=id;mutable.update{it.copy(imageId=id,error=null)}}}catch(e:Exception){if(e is CancellationException)throw e;if(repository.firebase.uid==uid)mutable.update{it.copy(error=e.message?:text(R.string.text_unable_to_read_the_image))}}}}
    fun newChat(){if(mutable.value.busy||mutable.value.loading)return;saved["conversationId"]=UUID.randomUUID().toString();saved["draft"]="";saved["imageId"]=null;mutable.update{it.copy(conversationId=saved.get<String>("conversationId")!!,messages=emptyList(),draft="",imageId=null,error=null,status="")}}
    fun history(){val uid=mutable.value.owner?:return;mutable.update{it.copy(historyLoaded=false)};viewModelScope.launch{try{val list=repository.history(uid);if(repository.firebase.uid==uid)mutable.update{it.copy(history=list,historyLoaded=true)}}catch(e:Exception){if(e is CancellationException)throw e;if(repository.firebase.uid==uid){val local=repository.localHistory(uid);mutable.update{it.copy(history=local,historyLoaded=true,status=text(R.string.text_showing_history_saved_on_this_device))}}}}}
    fun open(id:String){if(mutable.value.busy)return;val uid=mutable.value.owner?:return;saved["conversationId"]=id;saved["draft"]="";saved["imageId"]=null;job?.cancel();job=viewModelScope.launch{try{val local=repository.loadLocal(uid,id);repository.requireOwner(uid);mutable.update{it.copy(conversationId=id,messages=local,draft="",imageId=null,loading=true,error=null)};val cloud=repository.cloudMessages(uid,id);repository.requireOwner(uid);val merged=mergeChatMessages(local,cloud);repository.saveLocal(uid,id,merged);mutable.update{it.copy(messages=merged,status="")}}catch(e:Exception){if(e is CancellationException)throw e;if(repository.firebase.uid==uid)mutable.update{it.copy(status=text(R.string.text_showing_the_conversation_saved_on_this_device))}}finally{if(repository.firebase.uid==uid)mutable.update{it.copy(loading=false)}}}}
    fun send(retry:Boolean=false){
        val s=mutable.value;if(s.busy||s.loading)return;val uid=s.owner?:return
        val failed=s.messages.lastOrNull()?.takeIf{it.role=="user"&&it.status=="failed"}
        val message=if(retry&&failed!=null)failed.copy(status="sending",error=null)else ChatMessage(UUID.randomUUID().toString(),"user",s.draft.trim(),"sending",s.imageId,s.imageId!=null,sequence=(s.messages.maxOfOrNull{it.sequence}?:-1L)+1)
        if(message.text.isBlank()&&!message.hasImage){mutable.update{it.copy(error=text(R.string.text_enter_a_question_or_select_an_image))};return}
        if(message.text.length>8000){mutable.update{it.copy(error=text(R.string.text_questions_can_contain_up_to_8000_characters))};return}
        val id=s.conversationId.ifBlank{UUID.randomUUID().toString()};saved["conversationId"]=id
        val before=if(retry&&failed!=null)s.messages.dropLast(1)else s.messages
        val sending=before+message;mutable.update{it.copy(conversationId=id,messages=sending,busy=true,error=null,status=text(R.string.text_ai_is_replying),draft="",imageId=null)};saved["draft"]="";saved["imageId"]=null
        job=viewModelScope.launch{
            try{
                repository.saveLocal(uid,id,sending)
                val context=before.filter{it.status=="complete"}+message
                val text=repository.reply(uid,id,message.id,context)
                repository.requireOwner(uid)
                val result=before+message.copy(status="complete")+ChatMessage(UUID.randomUUID().toString(),"assistant",text,sequence=message.sequence+1)
                repository.saveLocal(uid,id,result,saved.get<String>("subject")?:"OTHER");mutable.update{it.copy(messages=result,status=text(R.string.text_saving_conversation))}
                try{repository.sync(uid,id,result.firstOrNull{it.role=="user"}?.text?.takeIf{it.isNotBlank()}?:text(R.string.text_image_question),result.takeLast(2));mutable.update{it.copy(status=text(R.string.library_saved))}}
                catch(e:Exception){if(e is CancellationException)throw e;repository.requireOwner(uid);mutable.update{it.copy(status=text(R.string.text_saved_on_this_device_sync_again_when_you_are_online))}}
            }catch(e:Exception){if(e is CancellationException)throw e;if(repository.firebase.uid==uid){val explanation=when(e){is java.net.ConnectException,is java.net.SocketTimeoutException,is java.net.UnknownHostException->text(R.string.text_unable_to_connect_to_the_ai_server_start_the_server_on_your_comp);is IllegalStateException->e.message?:text(R.string.text_ai_is_not_ready);else->text(R.string.text_unable_to_send_your_question_check_the_network_and_server_then_t)};val result=before+message.copy(status="failed",error=explanation);repository.saveLocal(uid,id,result);mutable.update{it.copy(messages=result,error=explanation,status=text(R.string.text_no_ai_response_received))}}}
            finally{if(repository.firebase.uid==uid)mutable.update{it.copy(busy=false)}}
        }
    }
    override fun onCleared(){repository.firebase.auth.removeAuthStateListener(listener);job?.cancel();super.onCleared()}
}


