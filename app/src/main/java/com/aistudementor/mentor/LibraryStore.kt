package com.aistudementor.mentor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** One encrypted, owner-scoped envelope commits content and its pending sync together. */
class LibraryStore(private val cache:PrivateCache){
    private data class Snapshot(val items:List<StudyItem>,val pending:Set<String>,val edited:Set<String> = emptySet())
    companion object { private val lock=Mutex() }

    private fun read(owner:String):Snapshot{
        val bytes=cache.read(owner,"library-v2")?:return Snapshot(cache.load(owner),emptySet())
        val root=JSONObject(String(bytes,Charsets.UTF_8))
        val values=root.getJSONArray("items")
        val pending=root.getJSONArray("pending")
        val edited=root.optJSONArray("edited")?:JSONArray()
        return Snapshot((0 until values.length()).map{itemFromJson(values.getJSONObject(it))},
            (0 until pending.length()).map{pending.getString(it)}.toSet(),
            (0 until edited.length()).map{edited.getString(it)}.toSet())
    }
    private fun write(owner:String,snapshot:Snapshot){
        val items=JSONArray();snapshot.items.sortedByDescending{it.createdAt}.forEach{items.put(itemToJson(it))}
        cache.write(owner,"library-v2",JSONObject().put("items",items).put("pending",JSONArray(snapshot.pending.toList())).put("edited",JSONArray(snapshot.edited.toList())).toString().toByteArray(Charsets.UTF_8))
    }
    suspend fun load(owner:String):List<StudyItem> = withContext(Dispatchers.IO){lock.withLock{read(owner).items.sortedByDescending{it.createdAt}}}
    suspend fun pending(owner:String):List<StudyItem> = withContext(Dispatchers.IO){lock.withLock{val s=read(owner);s.items.filter{it.id in s.pending}}}
    suspend fun metadataEdited(owner:String,id:String):Boolean = withContext(Dispatchers.IO){lock.withLock{id in read(owner).edited}}

    suspend fun archive(owner:String,incoming:List<StudyItem>):List<StudyItem> = withContext(Dispatchers.IO){lock.withLock{
        val old=read(owner);val items=old.items.associateByTo(linkedMapOf()){it.id};val pending=old.pending.toMutableSet()
        incoming.forEach{item->
            val existing=items[item.id]
            if(existing==null){items[item.id]=item;pending.add(item.id)}
            else if(existing.source=="chat_transcript"&&existing.localImageId==null&&item.localImageId!=null){
                items[item.id]=existing.copy(localImageId=item.localImageId,hasImage=item.hasImage)
                pending.add(item.id)
            }
        }
        val result=Snapshot(items.values.sortedByDescending{it.createdAt},pending,old.edited)
        if(result!=old)write(owner,result)
        result.items
    }}
    suspend fun mergeRemote(owner:String,incoming:List<StudyItem>,complete:Boolean=false):List<StudyItem> = withContext(Dispatchers.IO){lock.withLock{
        val old=read(owner);val oldById=old.items.associateBy{it.id}
        val pending=old.pending.toMutableSet()
        val items=if(complete)old.items.filter{it.id in old.pending}.associateByTo(linkedMapOf()){it.id}
            else old.items.associateByTo(linkedMapOf()){it.id}
        incoming.forEach{remote->
            val local=oldById[remote.id]
            items[remote.id]=if(local!=null&&remote.id in old.edited)local
                else{
                    pending.remove(remote.id)
                    remote.copy(localImageId=local?.localImageId?:remote.localImageId)
                }
        }
        val result=Snapshot(items.values.sortedByDescending{it.createdAt},pending,old.edited)
        write(owner,result);result.items
    }}
    suspend fun update(owner:String,id:String,bookmarked:Boolean?=null,subject:String?=null):List<StudyItem> = withContext(Dispatchers.IO){lock.withLock{
        require(subject==null||subject in subjectCodes)
        val old=read(owner);require(old.items.any{it.id==id})
        val items=old.items.map{if(it.id==id)it.copy(bookmarked=bookmarked?:it.bookmarked,subject=subject?:it.subject)else it}
        write(owner,Snapshot(items,old.pending+id,old.edited+id));items
    }}
    suspend fun synced(owner:String,sent:StudyItem){withContext(Dispatchers.IO){lock.withLock{
        val old=read(owner)
        // A bookmark edited during a request must stay queued for the next sync.
        if(old.items.firstOrNull{it.id==sent.id}==sent)write(owner,old.copy(pending=old.pending-sent.id,edited=old.edited-sent.id))
    }}}
}

internal fun itemToJson(item:StudyItem)=JSONObject().put("id",item.id).put("text",item.text)
    .put("subject",item.subject).put("createdAt",item.createdAt).put("bookmarked",item.bookmarked)
    .put("solution",JSONObject(item.solution)).put("imagePath",item.imagePath).put("source",item.source)
    .put("conversationId",item.conversationId).put("localImageId",item.localImageId).put("hasImage",item.hasImage)

internal fun itemFromJson(item:JSONObject):StudyItem{
    fun optional(key:String)=item.optString(key).takeUnless{it.isBlank()||it=="null"}
    return StudyItem(item.getString("id"),item.getString("text"),item.getString("subject"),item.getLong("createdAt"),
        item.getBoolean("bookmarked"),item.getJSONObject("solution").toMap(),optional("imagePath"),
        item.optString("source","question"),optional("conversationId"),optional("localImageId"),
        item.optBoolean("hasImage",optional("imagePath")!=null))
}
