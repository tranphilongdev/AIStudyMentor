package com.aistudementor.mentor

/** Keep unsynced turns and device images when refreshing a cloud transcript. */
fun mergeChatMessages(local:List<ChatMessage>,cloud:List<ChatMessage>):List<ChatMessage> {
    val localById=local.associateBy{it.id}
    val cloudIds=cloud.map{it.id}.toSet()
    return (cloud.map{message->message.copy(imageId=localById[message.id]?.imageId)}+
        local.filter{it.id !in cloudIds}).sortedBy{it.sequence}
}
