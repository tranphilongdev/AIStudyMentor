package com.aistudementor.mentor

import com.aistudementor.R
import android.content.Context
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ChatMessage(val id:String,val role:String,val text:String,val status:String="complete",val imageId:String?=null,val hasImage:Boolean=false,val createdAt:Long=System.currentTimeMillis(),val error:String?=null,val sequence:Long=0)
data class ChatSummary(val id:String,val title:String,val updatedAt:Long=0)
data class ChatState(val owner:String?=null,val conversationId:String="",val messages:List<ChatMessage> = emptyList(),val draft:String="",val imageId:String?=null,val busy:Boolean=false,val loading:Boolean=false,val error:String?=null,val status:String="",val serverUrl:String="",val history:List<ChatSummary> = emptyList(),val historyLoaded:Boolean=false)

class ChatRepository(private val context:Context,val firebase:FirebaseMentorRepository=FirebaseMentorRepository(context)){
    private fun text(id:Int,vararg args:Any?)=AppLanguage.getString(context,id,*args)
    private val preferences=context.getSharedPreferences("mentor_ai_server",0)
    private val defaultServer=if(android.os.Build.HARDWARE.let{it.contains("ranchu")||it.contains("goldfish")}||android.os.Build.MODEL.contains("sdk_gphone"))"http://10.0.2.2:8787" else "http://127.0.0.1:8787"
    var serverUrl:String
        get()=preferences.getString("url",defaultServer)!!
        set(value){val url=URL(value.trim().trimEnd('/'));require(url.userInfo==null&&url.query==null&&url.ref==null&&url.path.isEmpty()){ text(R.string.text_enter_the_server_base_address_for_example_http_10_0_2_2_8787) };require(url.protocol=="https"||(url.protocol=="http"&&url.host in setOf("10.0.2.2","127.0.0.1","localhost"))){text(R.string.text_use_https_for_network_servers_usb_and_android_emulator_connectio)};preferences.edit().putString("url",url.toString().trimEnd('/')).apply()}
    fun requireOwner(owner:String){if(firebase.uid!=owner)throw CancellationException("Account changed")}
    suspend fun image(owner:String,id:String):ByteArray?=withContext(Dispatchers.IO){requireOwner(owner);firebase.cache.read(owner,"chat-image-${id}")}
    suspend fun saveImage(owner:String,id:String,bytes:ByteArray)=withContext(Dispatchers.IO){requireOwner(owner);firebase.cache.write(owner,"chat-image-${id}",bytes)}
    suspend fun loadLocal(owner:String,id:String):List<ChatMessage> = withContext(Dispatchers.IO){requireOwner(owner);firebase.cache.read(owner,"chat-${id}")?.let{runCatching{val array=JSONArray(String(it));(0 until array.length()).map{n->val o=array.getJSONObject(n);ChatMessage(o.getString("id"),o.getString("role"),o.getString("text"),o.getString("status"),o.optString("imageId").takeUnless{s->s.isBlank()||s=="null"},o.optBoolean("hasImage"),o.getLong("createdAt"),o.optString("error").takeUnless{s->s.isBlank()||s=="null"},o.optLong("sequence",n.toLong()))}}.getOrDefault(emptyList())}?:emptyList()}
    suspend fun saveLocal(owner:String,id:String,messages:List<ChatMessage>,subject:String="OTHER")=withContext(Dispatchers.IO){requireOwner(owner);val array=JSONArray();messages.forEach{array.put(JSONObject().put("id",it.id).put("role",it.role).put("text",it.text).put("status",it.status).put("imageId",it.imageId).put("hasImage",it.hasImage).put("createdAt",it.createdAt).put("error",it.error).put("sequence",it.sequence))};firebase.cache.write(owner,"chat-${id}",array.toString().toByteArray());firebase.cache.write(owner,"chat-last",id.toByteArray())
        firebase.library.archive(owner,chatLibraryItems(id,messages,subject));requireOwner(owner)
        if(messages.isNotEmpty()){
            val title=messages.firstOrNull{it.role=="user"}?.text?.takeIf{it.isNotBlank()}?.take(80)?:""
            val summaries=(listOf(ChatSummary(id,title,messages.maxOf{it.createdAt}))+localHistory(owner).filter{it.id!=id}).sortedByDescending{it.updatedAt}.take(30)
            val index=JSONArray();summaries.forEach{index.put(JSONObject().put("id",it.id).put("title",it.title).put("updatedAt",it.updatedAt))};firebase.cache.write(owner,"chat-index",index.toString().toByteArray())
        }
    }
    suspend fun lastId(owner:String):String?=withContext(Dispatchers.IO){firebase.cache.read(owner,"chat-last")?.let{String(it)}}
    suspend fun localHistory(owner:String):List<ChatSummary> = withContext(Dispatchers.IO){requireOwner(owner);firebase.cache.read(owner,"chat-index")?.let{bytes->runCatching{val array=JSONArray(String(bytes));(0 until array.length()).map{val item=array.getJSONObject(it);ChatSummary(item.getString("id"),item.getString("title"),item.optLong("updatedAt"))}}.getOrDefault(emptyList())}?:emptyList()}
    suspend fun history(owner:String):List<ChatSummary>{requireOwner(owner);val local=localHistory(owner);val cloud=firebase.db.collection("users/${owner}/chats").orderBy("updatedAt",Query.Direction.DESCENDING).limit(30).get().await().documents.map{ChatSummary(it.id,it.getString("title")?:text(R.string.text_conversation),it.getTimestamp("updatedAt")?.toDate()?.time?:0)};requireOwner(owner);return (local+cloud).sortedByDescending{it.updatedAt}.distinctBy{it.id}.take(30)}
    suspend fun cloudMessages(owner:String,id:String):List<ChatMessage>{requireOwner(owner);return firebase.db.collection("users/${owner}/chats/${id}/messages").orderBy("sequence",Query.Direction.DESCENDING).limit(100).get().await().documents.map{d->ChatMessage(d.id,d.getString("role")?:"user",d.getString("text")?:"",d.getString("status")?:"complete",null,d.getBoolean("hasImage")==true,d.getTimestamp("createdAt")?.toDate()?.time?:0,d.getString("error"),d.getLong("sequence")?:0)}.reversed()}
    suspend fun sync(owner:String,id:String,title:String,messages:List<ChatMessage>){
        requireOwner(owner);val parent=firebase.db.document("users/${owner}/chats/${id}")
        val exists=parent.get().await().exists();requireOwner(owner)
        val batch=firebase.db.batch();if(!exists)batch.set(parent,mapOf("title" to title.take(80),"createdAt" to FieldValue.serverTimestamp(),"updatedAt" to FieldValue.serverTimestamp()))else batch.update(parent,"updatedAt",FieldValue.serverTimestamp())
        for(m in messages){val ref=parent.collection("messages").document(m.id);val old=ref.get().await();requireOwner(owner)
            if(!old.exists())batch.set(ref,mapOf("role" to m.role,"text" to m.text.take(16000),"status" to m.status,"hasImage" to m.hasImage,"source" to "chat_transcript","createdAt" to FieldValue.serverTimestamp(),"error" to (m.error?:""),"sequence" to m.sequence))
            else if(old.getString("status")!=m.status)batch.update(ref,mapOf("status" to m.status,"error" to (m.error?:"")))
        };batch.commit().await();requireOwner(owner)
        firebase.flushLibrary(owner,messages.filter{it.role=="assistant"}.map{it.id}.toSet())
    }

    suspend fun importLocalLibrary(owner:String,onImported:suspend ()->Unit={}){
        for(chat in localHistory(owner)){
            requireOwner(owner);firebase.library.archive(owner,chatLibraryItems(chat.id,loadLocal(owner,chat.id)));onImported()
        }
    }
    /** Import older transcripts without invoking AI or changing the active conversation. */
    suspend fun importLibrary(owner:String,onImported:suspend ()->Unit={}){
        val imported=withContext(Dispatchers.IO){firebase.cache.read(owner,"library-chat-imports")?.let{JSONObject(String(it,Charsets.UTF_8))}?:JSONObject()}
        var after:com.google.firebase.firestore.DocumentSnapshot?=null
        do{
            var query=firebase.db.collection("users/$owner/chats").orderBy("updatedAt",Query.Direction.DESCENDING).orderBy(com.google.firebase.firestore.FieldPath.documentId(),Query.Direction.DESCENDING).limit(20)
            after?.let{query=query.startAfter(it)}
            val page=withTimeout(12_000){query.get(com.google.firebase.firestore.Source.SERVER).await()}
            requireOwner(owner)
            for(chat in page.documents){
                val updated=chat.getTimestamp("updatedAt")?.toDate()?.time?:0L
                if(imported.has(chat.id)&&imported.optLong(chat.id)==updated)continue
                val cloud=mutableListOf<ChatMessage>();var messageAfter:com.google.firebase.firestore.DocumentSnapshot?=null
                do{
                    var messages=firebase.db.collection("users/$owner/chats/${chat.id}/messages").orderBy("sequence").orderBy(com.google.firebase.firestore.FieldPath.documentId()).limit(100)
                    messageAfter?.let{messages=messages.startAfter(it)}
                    val chunk=withTimeout(12_000){messages.get(com.google.firebase.firestore.Source.SERVER).await()};requireOwner(owner)
                    chunk.documents.forEach{d->cloud.add(ChatMessage(d.id,d.getString("role")?:"user",d.getString("text").orEmpty(),d.getString("status")?:"complete",hasImage=d.getBoolean("hasImage")==true,createdAt=d.getTimestamp("createdAt")?.toDate()?.time?:0,sequence=d.getLong("sequence")?:0))}
                    messageAfter=chunk.documents.lastOrNull()
                    if(chunk.size()<100)break
                }while(messageAfter!=null)
                val merged=mergeChatMessages(loadLocal(owner,chat.id),cloud)
                firebase.library.archive(owner,chatLibraryItems(chat.id,merged));requireOwner(owner)
                imported.put(chat.id,updated)
                withContext(Dispatchers.IO){firebase.cache.write(owner,"library-chat-imports",imported.toString().toByteArray(Charsets.UTF_8))}
                onImported()
            }
            after=page.documents.lastOrNull();if(page.size()<20)break
        }while(after!=null)
    }
    suspend fun reply(owner:String,conversationId:String,requestId:String,messages:List<ChatMessage>):String {
        requireOwner(owner);val user=firebase.auth.currentUser?:error(text(R.string.text_please_sign_in));val token=user.getIdToken(false).await().token?:error(text(R.string.text_your_session_has_expired));requireOwner(owner)
        val selected=messages.takeLast(13).toMutableList();while(selected.sumOf{it.text.take(8000).length}>30000&&selected.size>1)selected.removeAt(0)
        val imageIds=selected.filter{it.hasImage&&it.imageId!=null}.takeLast(2).mapNotNull{it.imageId}.toSet()
        val input=JSONArray();for((index,m) in selected.withIndex()){
            val data=JSONObject().put("role",m.role).put("text",m.text.take(8000))
            var attached=false
            if(m.imageId in imageIds){val bytes=image(owner,m.imageId!!);if(bytes!=null){data.put("image",JSONObject().put("mime","image/jpeg").put("base64",android.util.Base64.encodeToString(bytes,android.util.Base64.NO_WRAP)));attached=true}}
            if(m.hasImage&&!attached){
                if(index==selected.lastIndex)error(text(R.string.text_unable_to_read_the_selected_image_select_it_again_and_resend))
                data.put("text",(m.text.take(7800)+text(R.string.text_n_the_previous_image_is_unavailable_on_this_device_ask_the_user)).trim())
            }
            input.put(data)
        }
        val body=JSONObject().put("requestId",requestId).put("conversationId",conversationId).put("messages",input).toString();val base=serverUrl
        val answer=withContext(Dispatchers.IO){val connection=URL("${base}/v1/chat").openConnection() as HttpURLConnection
            try{connection.requestMethod="POST";connection.connectTimeout=10000;connection.readTimeout=110000;connection.instanceFollowRedirects=false;connection.doOutput=true;connection.setRequestProperty("Authorization","Bearer ${token}");connection.setRequestProperty("Content-Type","application/json; charset=utf-8");connection.outputStream.use{it.write(body.toByteArray(Charsets.UTF_8))};val code=connection.responseCode;val stream=if(code in 200..299)connection.inputStream else connection.errorStream;val result=JSONObject(stream?.bufferedReader(Charsets.UTF_8)?.use{it.readText()}?:"{}");if(code !in 200..299)throw IllegalStateException(ChatErrors.message(context,result.optJSONObject("error")?.optString("code").orEmpty()));result.getString("text")}
            finally{connection.disconnect()}
        };requireOwner(owner);return answer
    }
}

