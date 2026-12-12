package com.aistudementor.mentor

/** A reply ID is also its archive ID, so retries and history imports cannot duplicate it. */
fun chatLibraryItems(conversationId:String,messages:List<ChatMessage>,subject:String="OTHER"):List<StudyItem>{
    val result=linkedMapOf<String,StudyItem>()
    var question:ChatMessage?=null
    for(message in messages){
        if(message.role=="user"){
            question=message.takeIf{it.status=="complete"}
        }else if(message.role=="assistant"&&message.status=="complete"&&message.text.isNotBlank()){
            val user=question?:continue
            result[message.id]=StudyItem(message.id,user.text,subject.takeIf{it in subjectCodes}?:"OTHER",
                message.createdAt,false,mapOf("answer" to message.text),source="chat_transcript",
                conversationId=conversationId,localImageId=user.imageId,hasImage=user.hasImage)
        }
    }
    return result.values.toList()
}

data class LibraryFilter(val query:String="",val subject:String?=null,val bookmarked:Boolean=false){
    fun apply(items:List<StudyItem>):List<StudyItem>{
        val needle=normalizedSearch(query)
        return items.filter{item->
            (!bookmarked||item.bookmarked)&&(subject==null||item.subject==subject)&&
                (needle.isEmpty()||normalizedSearch(item.text+" "+item.solution.values.joinToString(" ")).contains(needle))
        }
    }
}
