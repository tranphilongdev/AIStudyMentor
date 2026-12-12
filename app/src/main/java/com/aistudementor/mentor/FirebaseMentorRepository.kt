package com.aistudementor.mentor

import com.aistudementor.R
import android.content.Context
import com.aistudementor.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.Query
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

class OwnerSession(val uid:String):AbstractCoroutineContextElement(Key){companion object Key:CoroutineContext.Key<OwnerSession>}
class MentorApiException(val code:String,message:String):Exception(message)

/** Firebase identity and server-owned results. No OpenAI key is ever read in this module. */
class FirebaseMentorRepository(private val context:Context) {
    private fun text(id:Int,vararg args:Any?)=AppLanguage.getString(context,id,*args)
    private val appName=if(BuildConfig.USE_EMULATORS)"mentor-local" else "mentor-cloud"
    private val app:FirebaseApp=FirebaseApp.getApps(context).firstOrNull{it.name==appName}?:FirebaseApp.initializeApp(context,
        if(BuildConfig.USE_EMULATORS) FirebaseOptions.Builder(FirebaseOptions.fromResource(context)?:throw IllegalStateException(text(R.string.text_firebase_android_configuration_is_missing))).setProjectId("demo-ai-study-mentor").setStorageBucket("demo-ai-study-mentor.appspot.com").build()
        else FirebaseOptions.fromResource(context)?:throw IllegalStateException(text(R.string.text_firebase_android_configuration_is_missing)),appName)
    val auth:FirebaseAuth=FirebaseAuth.getInstance(app)
    val db:FirebaseFirestore=FirebaseFirestore.getInstance(app)
    private val storage=FirebaseStorage.getInstance(app).apply{maxUploadRetryTimeMillis=45000;maxDownloadRetryTimeMillis=30000;maxOperationRetryTimeMillis=15000}
    val cache=PrivateCache(context,"${app.options.projectId}:${appName}")
    val library=LibraryStore(cache)
    init {
        // Firestore cache is memory-only; persistent private projections use encrypted app storage.
        if(!initialized){db.firestoreSettings=FirebaseFirestoreSettings.Builder().setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
            if(BuildConfig.USE_EMULATORS){auth.useEmulator("10.0.2.2",9099);db.useEmulator("10.0.2.2",8080);storage.useEmulator("10.0.2.2",9199)};initialized=true}
    }
    companion object {private var initialized=false;private val librarySyncLock=Mutex()}
    val uid get()=auth.currentUser?.uid
    val freeCloud get()=!BuildConfig.USE_EMULATORS&&BuildConfig.FREE_CLOUD
    fun historyPath(owner:String)="users/${owner}/${if(freeCloud)"notes" else "questions"}"
    suspend fun call(name:String,data:Map<String,Any?> = emptyMap(),expectedUid:String?=null):Map<String,Any?> {
        require(name.matches(Regex("[A-Za-z][A-Za-z0-9_]*")))
        val user=auth.currentUser?:throw MentorApiException("UNAUTHENTICATED",text(R.string.text_please_sign_in_alt))
        val owner=expectedUid?:currentCoroutineContext()[OwnerSession]?.uid?:user.uid
        if(user.uid!=owner)throw CancellationException("Account changed")
        if(freeCloud){val result=FreeCloudStore(db,auth,context).call(name,data,owner);if(uid!=owner)throw CancellationException("Account changed");return result}
        // Capture the token from this FirebaseUser, never from a later active account.
        val token=user.getIdToken(false).await().token?:throw MentorApiException("UNAUTHENTICATED",text(R.string.text_your_session_has_expired))
        if(uid!=owner)throw CancellationException("Account changed")
        val project=app.options.projectId?:error(text(R.string.text_project_id_is_missing))
        val endpoint=if(BuildConfig.USE_EMULATORS)"http://10.0.2.2:5001/${project}/${BuildConfig.FUNCTIONS_REGION}/${name}" else "https://${BuildConfig.FUNCTIONS_REGION}-${project}.cloudfunctions.net/${name}"
        val result=withContext(Dispatchers.IO){
            val connection=URL(endpoint).openConnection() as HttpURLConnection
            try{connection.requestMethod="POST";connection.connectTimeout=15000;connection.readTimeout=45000;connection.instanceFollowRedirects=false;connection.doOutput=true
                connection.setRequestProperty("Content-Type","application/json; charset=utf-8");connection.setRequestProperty("Authorization","Bearer ${token}")
                connection.outputStream.use{it.write(JSONObject().put("data",JSONObject(data)).toString().toByteArray(Charsets.UTF_8))}
                val status=connection.responseCode;val stream=if(status in 200..299)connection.inputStream else connection.errorStream
                val response=JSONObject(stream?.bufferedReader(Charsets.UTF_8)?.use{it.readText()}?:"{}")
                if(response.has("error")){val e=response.getJSONObject("error");throw MentorApiException(e.optString("status"),e.optString("message",text(R.string.text_the_service_is_not_ready)))}
                if(status !in 200..299)throw MentorApiException("UNAVAILABLE",text(R.string.text_unable_to_connect_to_the_server))
                (response.optJSONObject("result")?:response.optJSONObject("data"))?.toMap()?:emptyMap()
            }finally{connection.disconnect()}
        }
        if(uid!=owner)throw CancellationException("Account changed")
        return result
    }
    suspend fun signIn(email:String,password:String){auth.signInWithEmailAndPassword(email.trim(),password).await()}
    suspend fun register(email:String,password:String){auth.createUserWithEmailAndPassword(email.trim(),password).await()}
    suspend fun reset(email:String){auth.sendPasswordResetEmail(email.trim()).await()}
    suspend fun profile():LearningProfile {val p=call("ensureProfile");return profileFrom(p)}
    fun profileFrom(p:Map<String,Any?>)=LearningProfile(p["displayName"] as? String?:"",p["educationLevel"] as? String?:"HIGH_SCHOOL",p["explanationStyle"] as? String?:"STEP_BY_STEP",(p["subjects"] as? List<*>)?.filterIsInstance<String>()?:emptyList(),p["onboardingCompleted"]==true)
    suspend fun history(owner:String,after:DocumentSnapshot?=null):Pair<List<StudyItem>,DocumentSnapshot?> {
        var q:Query=db.collection(historyPath(owner)).orderBy("createdAt",Query.Direction.DESCENDING).orderBy(com.google.firebase.firestore.FieldPath.documentId(),Query.Direction.DESCENDING).limit(20)
        if(after!=null)q=q.startAfter(after)
        val page=q.get(com.google.firebase.firestore.Source.SERVER).await();return page.documents.map(::studyItem) to page.documents.lastOrNull()
    }
    @Suppress("UNCHECKED_CAST") fun studyItem(d:DocumentSnapshot):StudyItem{
        val source=if(freeCloud)d.getString("source")?:"user_note" else "question"
        val created=when(val value=d.get("createdAt")){is Number->value.toLong();is com.google.firebase.Timestamp->value.toDate().time;else->0L}
        val solution=when{source=="chat_transcript"->mapOf("answer" to d.getString("answer").orEmpty());freeCloud->emptyMap();else->d.get("solution") as? Map<String,Any?> ?: emptyMap()}
        return StudyItem(d.id,d.getString("text").orEmpty(),d.getString("subject")?:"OTHER",
            if(source=="chat_transcript")d.getLong("answeredAt")?:created else created,
            d.getBoolean("bookmarked")?:false,solution,d.getString("imagePath"),source,
            d.getString("conversationId"),d.getString("imageId")?.takeIf{it.isNotBlank()},
            d.getBoolean("hasImage")==true||d.getString("imagePath")!=null)
    }

    suspend fun flushLibrary(owner:String,only:Set<String>?=null,onSaved:suspend (Int,Int)->Unit={_,_->}){
        librarySyncLock.withLock{
        val pending=library.pending(owner).filter{only==null||it.id in only}
        pending.forEachIndexed{index,item->
            if(uid!=owner)throw CancellationException("Account changed")
            withTimeout(12_000){
                if(freeCloud&&item.source=="chat_transcript")saveChatArchive(owner,item,library.metadataEdited(owner,item.id))
                else if(freeCloud)call("updateLibraryItem",mapOf("questionId" to item.id,"bookmarked" to item.bookmarked,"subject" to item.subject),owner)
                else call("setBookmark",mapOf("questionId" to item.id,"value" to item.bookmarked),owner)
            }
            if(uid!=owner)throw CancellationException("Account changed")
            library.synced(owner,item);onSaved(index+1,pending.size)
        }
        }
    }
    private suspend fun saveChatArchive(owner:String,item:StudyItem,metadataEdited:Boolean){
        val answer=item.solution["answer"] as? String?:error("Missing archived answer")
        require(answer.isNotBlank()&&answer.length<=16000&&item.text.length<=8000&&item.subject in subjectCodes)
        val ref=db.document("users/$owner/notes/${item.id}")
        db.runTransaction{tx->
            if(uid!=owner)throw CancellationException("Account changed")
            val existing=tx.get(ref)
            if(!existing.exists())tx.set(ref,mapOf("text" to item.text,"subject" to item.subject,
                "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),"bookmarked" to item.bookmarked,
                "source" to "chat_transcript","answer" to answer,"conversationId" to item.conversationId,
                "imageId" to item.localImageId.orEmpty(),"hasImage" to item.hasImage,"answeredAt" to item.createdAt))
            else{
                check(existing.getString("source")=="chat_transcript"&&existing.getString("conversationId")==item.conversationId&&existing.getString("answer")==answer)
                if(metadataEdited)tx.update(ref,mapOf("bookmarked" to item.bookmarked,"subject" to item.subject))
            }
        }.await()
    }
    suspend fun upload(owner:String,id:String,bytes:ByteArray):String {check(uid==owner);val path="private/${owner}/questions/${id}/question.jpg";val ref=storage.reference.child(path);val exists=try{ref.metadata.await();true}catch(e:com.google.firebase.storage.StorageException){if(e.errorCode==com.google.firebase.storage.StorageException.ERROR_OBJECT_NOT_FOUND)false else throw e};check(uid==owner);if(!exists){val task=ref.putBytes(bytes,StorageMetadata.Builder().setContentType("image/jpeg").build());try{task.await()}catch(e:CancellationException){task.cancel();throw e}};check(uid==owner);return path}
    suspend fun image(owner:String,item:StudyItem):ByteArray? = withContext(Dispatchers.IO){
        check(uid==owner);item.localImageId?.let{cache.read(owner,"chat-image-$it")}?:cache.read(owner,"image-${item.id}")?:item.imagePath?.let{path->runCatching{val bytes=storage.reference.child(path).getBytes(4*1024*1024).await();cache.write(owner,"image-${item.id}",bytes);bytes}.getOrNull()}
    }
    fun signOut(){auth.signOut()}
}
