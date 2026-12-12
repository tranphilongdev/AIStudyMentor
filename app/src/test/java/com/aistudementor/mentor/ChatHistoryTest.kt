package com.aistudementor.mentor

import org.junit.Assert.*
import org.junit.Test

class ChatHistoryTest {
    @Test fun missingCloudTranscriptKeepsFailedLocalTurn(){
        val failed=ChatMessage("pending","user","Bài tập",status="failed",imageId="photo",hasImage=true,sequence=2)
        assertEquals(listOf(failed),mergeChatMessages(listOf(failed),emptyList()))
    }
    @Test fun syncedTurnKeepsDeviceImageWithoutDuplicatingMessage(){
        val local=ChatMessage("same","user","",imageId="photo",hasImage=true)
        val cloud=local.copy(imageId=null)
        val result=mergeChatMessages(listOf(local),listOf(cloud))
        assertEquals(1,result.size);assertEquals("photo",result.single().imageId)
    }
    @Test fun cloudAndUnsyncedTurnsStayInConversationOrder(){
        val local=listOf(ChatMessage("last","user","Tiếp theo",status="failed",sequence=2))
        val cloud=listOf(ChatMessage("first","user","Hỏi",sequence=0),ChatMessage("answer","assistant","Đáp",sequence=1))
        assertEquals(listOf("first","answer","last"),mergeChatMessages(local,cloud).map{it.id})
    }
}
