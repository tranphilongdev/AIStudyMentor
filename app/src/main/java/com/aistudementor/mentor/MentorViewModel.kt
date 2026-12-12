package com.aistudementor.mentor

import com.aistudementor.R
import android.app.Application
import android.net.Uri
import android.util.Patterns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import org.json.JSONObject
import java.util.UUID

class MentorViewModel(application:Application,private val saved:SavedStateHandle):AndroidViewModel(application) {
    private fun text(id:Int,vararg args:Any?)=AppLanguage.getString(getApplication(),id,*args)
    val repository=FirebaseMentorRepository(application)
    private val chats by lazy{ChatRepository(getApplication(),repository)}
    private fun cancelled(e:Exception)=e is CancellationException&&e !is TimeoutCancellationException
    private val mutable=MutableStateFlow(MentorState())
    val state=mutable.asStateFlow()
    val imageBytes=MutableStateFlow<ByteArray?>(null)
    var draft:String get()=saved["draft"]?:"";set(value){if(saved.get<String>("draft")!=value&&!mutable.value.busy)saved["requestId"]=null;saved["draft"]=value}
    var subject:String? get()=saved["subject"];set(value){if(saved.get<String>("subject")!=value&&!mutable.value.busy)saved["requestId"]=null;saved["subject"]=value}
    private var cursor:DocumentSnapshot?=null
    private var sessionJob:Job?=null
    private var syncJob:Job?=null
    private var requestListener:ListenerRegistration?=null
    private val authListener=FirebaseAuth.AuthStateListener{auth->startSession(auth.currentUser?.uid)}
    init {repository.auth.addAuthStateListener(authListener)}
    private fun startSession(uid:String?){
        sessionJob?.cancel();syncJob?.cancel();requestListener?.remove();cursor=null;imageBytes.value=null
        StudyReminders.activate(getApplication(),uid)
        mutable.value=MentorState(uid=uid,busy=uid!=null)
        if(uid==null)return
        if(saved.get<String>("draftUid")!=uid){saved["draft"]="";saved["requestId"]=null;saved["subject"]=null};saved["draftUid"]=uid
        sessionJob=viewModelScope.launch(OwnerSession(uid)){
            val cached=repository.library.load(uid)
            val profile=withContext(Dispatchers.IO){repository.cache.read(uid,"profile")?.let{runCatching{repository.profileFrom(JSONObject(String(it)).toMap())}.getOrNull()}}
            if(repository.uid!=uid)return@launch
            val progress=withContext(Dispatchers.IO){repository.cache.read(uid,"dashboard")?.let{runCatching{JSONObject(String(it)).toMap()}.getOrNull()}?:emptyMap()}
            mutable.update{it.copy(items=cached,profile=profile,progress=progress,busy=profile==null)}
            imageBytes.value=withContext(Dispatchers.IO){repository.cache.read(uid,"draft-image")}
            try{val p=withTimeout(12_000){repository.profile()};if(repository.uid!=uid)return@launch
                withContext(Dispatchers.IO){repository.cache.write(uid,"profile",JSONObject(mapOf("displayName" to p.displayName,"educationLevel" to p.educationLevel,"explanationStyle" to p.explanationStyle,"subjects" to p.subjects,"onboardingCompleted" to p.onboardingCompleted)).toString().toByteArray())}
                mutable.update{it.copy(profile=p,busy=false)}
                refresh()
                if(!repository.freeCloud)saved.get<String>("requestId")?.let{observeRequest(uid,it)}
            }catch(e:Exception){if(cancelled(e))throw e;if(repository.uid==uid)mutable.update{it.copy(busy=false,offline=true,error=if(profile==null)friendly(e)else null)}}
        }
    }
    fun auth(email:String,password:String,confirm:String?,register:Boolean){
        if(mutable.value.busy)return
        if(!Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()){error(text(R.string.text_please_enter_a_valid_email_address));return}
        if(register && (password.length<8||!password.any(Char::isUpperCase)||!password.any(Char::isLowerCase)||!password.any(Char::isDigit)||password.all(Char::isLetterOrDigit))){error(text(R.string.text_use_at_least_8_characters_including_uppercase_and_lowercase_lett));return}
        if(register&&password!=confirm){error(text(R.string.text_the_passwords_do_not_match));return}
        if(password.isBlank()){error(text(R.string.text_please_enter_your_password));return}
        mutable.update{it.copy(busy=true,error=null)}
        viewModelScope.launch{try{if(register)repository.register(email,password)else repository.signIn(email,password)}catch(e:Exception){if(e is CancellationException)throw e;mutable.update{it.copy(busy=false,error=friendly(e))}}}
    }
    fun reset(email:String){if(!Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()){error(text(R.string.text_enter_your_email_to_receive_password_reset_instructions));return};run{repository.reset(email);notice(text(R.string.text_if_the_email_is_eligible_password_reset_instructions_will_be_sen))}}
    fun saveProfile(name:String,level:String,style:String,subjects:List<String>){if(name.isBlank()||subjects.isEmpty()){error(text(R.string.text_enter_your_name_and_select_at_least_one_subject));return};run{val p=repository.call("updateProfile",mapOf("displayName" to name,"educationLevel" to level,"explanationStyle" to style,"subjects" to subjects,"onboardingCompleted" to true));mutable.update{it.copy(profile=repository.profileFrom(p))};val uid=repository.uid?:return@run;withContext(Dispatchers.IO){repository.cache.write(uid,"profile",JSONObject(p).toString().toByteArray())};refresh()}}
    fun refresh(){val owner=repository.uid?:return;viewModelScope.launch(OwnerSession(owner)){try{if(!mutable.value.syncing)loadPage(owner,true);val q=repository.call("getQuota");if(repository.uid!=owner)return@launch;mutable.update{it.copy(quota=Quota((q["remaining"] as Number).toInt(),(q["limit"] as Number).toInt(),(q["resetAt"] as Number).toLong()))};val p=repository.call("getLearningDashboard");if(repository.uid!=owner)return@launch;mutable.update{it.copy(progress=p)};withContext(Dispatchers.IO){repository.cache.write(owner,"dashboard",JSONObject(p).toString().toByteArray())};repository.call("recordActivity")}catch(e:Exception){if(e is CancellationException)throw e;if(repository.uid==owner)mutable.update{it.copy(offline=true,error=friendly(e))}}}}
    private suspend fun loadPage(owner:String,first:Boolean){
        val (items,last)=withTimeout(12_000){repository.history(owner,if(first)null else cursor)}
        if(repository.uid!=owner)return
        cursor=last;val all=repository.library.mergeRemote(owner,items)
        if(repository.uid==owner)mutable.update{it.copy(items=all,offline=false,hasMore=items.size==20)}
    }
    private suspend fun showCachedLibrary(owner:String){
        val items=repository.library.load(owner)
        if(repository.uid==owner)mutable.update{s->s.copy(items=items,detail=s.detail?.let{d->items.firstOrNull{it.id==d.id}?:d})}
    }
    fun syncHistory(includeImages:Boolean=false){
        if(mutable.value.syncing)return;val owner=repository.uid?:return
        mutable.update{it.copy(syncing=true,syncMessage=text(R.string.text_reading_your_full_history))}
        syncJob=viewModelScope.launch(OwnerSession(owner)){
            try{
                showCachedLibrary(owner)
                if(repository.freeCloud)chats.importLocalLibrary(owner){showCachedLibrary(owner)}
                var after:DocumentSnapshot?=null;val all=linkedMapOf<String,StudyItem>()
                do{val (page,last)=withTimeout(12_000){repository.history(owner,after)};if(repository.uid!=owner)return@launch;page.forEach{all[it.id]=it};after=last
                    mutable.update{it.copy(items=(all.values+it.items).distinctBy{q->q.id}.sortedByDescending{q->q.createdAt},syncMessage=text(R.string.text_loaded_questions, all.size))}
                    if(page.size<20)break
                }while(after!=null)
                repository.library.mergeRemote(owner,all.values.toList(),complete=true)
                showCachedLibrary(owner)
                if(repository.freeCloud){
                    mutable.update{it.copy(syncMessage=text(R.string.library_importing_chats))}
                    chats.importLibrary(owner){showCachedLibrary(owner)}
                }
                repository.flushLibrary(owner){done,total->if(repository.uid==owner)mutable.update{it.copy(syncMessage=text(R.string.library_saving,done,total))}}
                val complete=repository.library.load(owner)
                if(repository.uid!=owner)return@launch
                mutable.update{it.copy(items=complete,historyComplete=true,hasMore=false,offline=false)}
                var missing=0
                if(includeImages){val images=complete.filter{it.hasImage};images.forEachIndexed{i,item->
                    if(repository.uid!=owner)return@launch
                    mutable.update{it.copy(syncMessage=text(R.string.text_saving_image, i+1, images.size))}
                    if(withTimeout(12_000){repository.image(owner,item)}==null)missing++
                }}
                if(repository.uid==owner)mutable.update{it.copy(syncMessage=if(missing>0)text(R.string.text_saved_questions_images_could_not_be_downloaded_try_again_when_on, complete.size, missing) else text(R.string.text_synced_questions, complete.size, if(includeImages)text(R.string.text_and_images) else ""))}
            }catch(e:Exception){if(cancelled(e))throw e;if(repository.uid==owner){showCachedLibrary(owner);mutable.update{it.copy(offline=true,syncMessage=text(R.string.library_offline_content))}}}
            finally{if(repository.uid==owner)mutable.update{it.copy(syncing=false)}}
        }
    }
    fun cancelSync(){syncJob?.cancel();mutable.update{it.copy(syncing=false,syncMessage=text(R.string.text_sync_stopped_previously_saved_content_is_still_available))}}
    fun checkRequest(){val owner=repository.uid?:return;val id=saved.get<String>("requestId")?:mutable.value.request?.id?:return;viewModelScope.launch(OwnerSession(owner)){try{repository.call("recoverRequest",mapOf("requestId" to id));if(repository.uid==owner)observeRequest(owner,id)}catch(e:Exception){if(e is CancellationException)throw e;if(repository.uid==owner)error(friendly(e))}}}
    fun loadMore(){val uid=repository.uid?:return;run{loadPage(uid,false)}}
    fun selectImage(uri:Uri){val owner=repository.uid?:return;run{val bytes=ImageProcessor.read(getApplication(),uri);if(repository.uid!=owner)return@run;imageBytes.value=bytes;withContext(Dispatchers.IO){repository.cache.write(owner,"draft-image",bytes)};saved["requestId"]=null}}
    fun removeImage(){val owner=repository.uid?:return;imageBytes.value=null;saved["requestId"]=null;viewModelScope.launch(Dispatchers.IO){repository.cache.write(owner,"draft-image",byteArrayOf())}}
    fun submit(parentId:String?=null,mode:String="answer"){
        if(mutable.value.busy||mutable.value.request?.status in listOf("pending","processing"))return
        val owner=repository.uid?:return;val text=draft.trim();val bytes=imageBytes.value?.takeIf{it.isNotEmpty()};if(text.isBlank()&&bytes==null){error(text(R.string.text_enter_a_question_or_attach_an_image));return}
        val id=saved.get<String>("requestId")?:UUID.randomUUID().toString().also{saved["requestId"]=it}
        if(repository.freeCloud){run{repository.call("saveNote",mapOf("requestId" to id,"text" to text,"subjectHint" to subject));notice(text(R.string.text_question_saved_to_firebase_open_library_to_view_it_ai_is_unavail));refresh()};return}
        mutable.update{it.copy(busy=true,error=null)}
        viewModelScope.launch(OwnerSession(owner)){try{val path=bytes?.let{repository.upload(owner,id,it)};repository.call("submitQuestion",mapOf("requestId" to id,"text" to text,"imagePath" to path,"subjectHint" to subject,"parentId" to parentId,"mode" to mode));if(repository.uid==owner)observeRequest(owner,id)}catch(e:Exception){if(e is CancellationException)throw e;if(repository.uid==owner){mutable.update{it.copy(busy=false,error=friendly(e),request=RequestState(id,"waiting_network"))};observeRequest(owner,id)}}}
    }
    private fun observeRequest(owner:String,id:String){requestListener?.remove();requestListener=repository.db.document("users/${owner}/requests/${id}").addSnapshotListener{doc,e->
        if(repository.uid!=owner)return@addSnapshotListener
        if(e!=null){mutable.update{it.copy(busy=false,error=friendly(e))};return@addSnapshotListener}
        val status=doc?.getString("status")?:return@addSnapshotListener;val kind=doc.getString("kind")?:"answer"
        mutable.update{it.copy(busy=status in listOf("pending","processing"),request=RequestState(id,status,kind,doc.getString("error")))}
        if(status=="succeeded"){saved["requestId"]=null;requestListener?.remove();refresh();if(kind=="quiz")loadQuiz(id)else openDetail(id)}
        if(status=="failed"){saved["requestId"]=null;requestListener?.remove();mutable.update{it.copy(error=text(R.string.text_unable_to_create_a_solution))};refresh()}
    }}
    fun openDetail(id:String){
        val owner=repository.uid?:return
        mutable.update{it.copy(detail=it.items.firstOrNull{q->q.id==id})}
        viewModelScope.launch(OwnerSession(owner)){
            showCachedLibrary(owner)
            val cached=mutable.value.items.firstOrNull{it.id==id}
            if(repository.uid!=owner)return@launch
            if(cached!=null)mutable.update{it.copy(detail=cached)}
            if(cached!=null&&mutable.value.offline)return@launch
            try{
                val doc=withTimeout(12_000){repository.db.document("${repository.historyPath(owner)}/$id").get(com.google.firebase.firestore.Source.SERVER).await()}
                if(repository.uid!=owner)return@launch
                if(doc.exists()){
                    repository.library.mergeRemote(owner,listOf(repository.studyItem(doc)));showCachedLibrary(owner)
                    if(repository.uid==owner)mutable.update{s->s.copy(detail=s.items.firstOrNull{it.id==id}?:cached)}
                }else if(cached==null)error(text(R.string.text_this_content_is_unavailable_on_this_device))
            }catch(e:Exception){if(cancelled(e))throw e;if(repository.uid==owner)mutable.update{it.copy(offline=true,error=if(cached==null)friendly(e)else null)}}
        }
    }
    fun bookmark(item:StudyItem)=updateLibraryItem(item,bookmarked=!item.bookmarked)
    fun changeLibrarySubject(item:StudyItem,subject:String)=updateLibraryItem(item,subject=subject)
    private fun updateLibraryItem(item:StudyItem,bookmarked:Boolean?=null,subject:String?=null){
        val owner=repository.uid?:return
        viewModelScope.launch(OwnerSession(owner)){
            try{
                repository.library.update(owner,item.id,bookmarked,subject);showCachedLibrary(owner)
                repository.flushLibrary(owner,setOf(item.id))
            }catch(e:Exception){if(cancelled(e))throw e;if(repository.uid==owner)mutable.update{it.copy(offline=true,notice=text(R.string.library_changes_offline))}}
        }
    }
    fun createQuiz(subject:String){if(mutable.value.busy||mutable.value.request?.status in listOf("pending","processing"))return;val owner=repository.uid?:return;val id=UUID.randomUUID().toString();saved["requestId"]=id;run{repository.call("createQuiz",mapOf("requestId" to id,"subject" to subject));if(repository.uid==owner)observeRequest(owner,id)}}
    private fun loadQuiz(id:String){val uid=repository.uid?:return;viewModelScope.launch{try{val d=repository.db.document("users/${uid}/quizAttempts/${id}").get().await();if(repository.uid==uid)mutable.update{it.copy(quiz=d.data?.plus("id" to id))}}catch(e:Exception){if(e is CancellationException)throw e;if(repository.uid==uid)error(friendly(e))}}}
    fun answerQuiz(index:Int,choice:Int){val q=mutable.value.quiz?:return;val id=q["id"] as? String?:return;run{repository.call("submitQuizAnswer",mapOf("attemptId" to id,"index" to index,"choice" to choice));loadQuiz(id);refresh()}}
    fun loadInbox(){val uid=repository.uid?:return;run{val s=repository.db.collection("users/${uid}/inbox").orderBy("createdAt",com.google.firebase.firestore.Query.Direction.DESCENDING).limit(30).get().await();if(repository.uid==uid)mutable.update{it.copy(inbox=s.documents.map{d->(d.data?:emptyMap()).plus("id" to d.id)})}}}
    fun markRead(id:String){run{repository.call("markRead",mapOf("notificationId" to id));loadInbox()}}
    fun clearCompletedRequest(){mutable.update{it.copy(request=null)}}
    fun clearQuiz(){mutable.update{it.copy(quiz=null)}}
    fun resumeQuiz(){val owner=repository.uid?:return;run{val page=repository.db.collection("users/${owner}/quizAttempts").orderBy("createdAt",com.google.firebase.firestore.Query.Direction.DESCENDING).limit(1).get().await();if(repository.uid==owner){val latest=page.documents.firstOrNull();mutable.update{it.copy(quiz=latest?.data?.plus("id" to latest.id),notice=if(latest==null)text(R.string.text_you_have_no_practice_quizzes_yet) else null)}}}}
    fun logout(){requestListener?.remove();sessionJob?.cancel();syncJob?.cancel();StudyReminders.activate(getApplication(),null);saved["draft"]="";saved["requestId"]=null;saved["subject"]=null;imageBytes.value=null;repository.signOut();mutable.value=MentorState()}
    fun consumeMessage(){mutable.update{it.copy(error=null,notice=null)}}
    private fun notice(value:String){mutable.update{it.copy(notice=value)}}
    private fun error(value:String){mutable.update{it.copy(error=value)}}
    private fun run(action:suspend ()->Unit){if(mutable.value.busy)return;val owner=repository.uid;mutable.update{it.copy(busy=true,error=null)};viewModelScope.launch{try{if(owner!=null)withContext(OwnerSession(owner)){action()}else action()}catch(e:Exception){if(e is CancellationException)throw e;if(repository.uid==owner)error(friendly(e))}finally{if(repository.uid==owner)mutable.update{it.copy(busy=false)}}}}
    private fun friendly(e:Exception):String=when(e){is com.google.firebase.storage.StorageException->when(e.errorCode){com.google.firebase.storage.StorageException.ERROR_NOT_AUTHORIZED->text(R.string.text_you_do_not_have_permission_to_access_this_image);com.google.firebase.storage.StorageException.ERROR_OBJECT_NOT_FOUND->text(R.string.text_this_image_is_no_longer_on_the_server);com.google.firebase.storage.StorageException.ERROR_RETRY_LIMIT_EXCEEDED->text(R.string.text_image_upload_was_interrupted_keep_your_question_and_resend_when);else->text(R.string.text_unable_to_upload_the_image_check_your_network_and_try_again)};is FirebaseAuthException->when(e.errorCode){"ERROR_USER_DISABLED"->text(R.string.text_your_account_has_been_disabled_please_contact_support);"ERROR_INVALID_CREDENTIAL","ERROR_WRONG_PASSWORD","ERROR_USER_NOT_FOUND"->text(R.string.text_incorrect_email_or_password);"ERROR_EMAIL_ALREADY_IN_USE"->text(R.string.text_unable_to_register_with_these_details_try_signing_in_or_resettin);else->text(R.string.text_unable_to_authenticate_check_your_connection_and_try_again)};is MentorApiException->when(e.code){"INTERNAL","UNAVAILABLE","DEADLINE_EXCEEDED"->text(R.string.text_the_service_is_not_ready_check_your_connection_and_try_again);"UNAUTHENTICATED"->text(R.string.text_your_session_has_expired_please_sign_in_again);"RESOURCE_EXHAUSTED"->text(R.string.api_error_quota);"PERMISSION_DENIED"->text(R.string.api_error_permission);else->text(R.string.text_unable_to_complete_the_action)};is IllegalArgumentException->e.message?:text(R.string.text_invalid_data);else->text(R.string.text_unable_to_connect_to_the_server_you_can_read_downloaded_content)}
    override fun onCleared(){repository.auth.removeAuthStateListener(authListener);requestListener?.remove();super.onCleared()}
}
