package com.aistudementor.mentor

import org.junit.Assert.*
import org.junit.Test

class ChatLibraryTest {
    @Test fun completedReplyKeepsQuestionAnswerAndPhotoForReview(){
        val question=ChatMessage("q","user","",imageId="photo",hasImage=true,sequence=0)
        val answer=ChatMessage("a","assistant","The answer is 8.",createdAt=1234,sequence=1)
        val item=chatLibraryItems("conversation",listOf(question,answer),"MATHEMATICS").single()
        assertEquals("a",item.id);assertEquals("The answer is 8.",item.solution["answer"])
        assertEquals("photo",item.localImageId);assertTrue(item.hasImage)
        assertEquals("MATHEMATICS",item.subject);assertEquals("conversation",item.conversationId)
    }
    @Test fun failedAndUnansweredTurnsAreNotSavedAsSolutions(){
        val turns=listOf(ChatMessage("q","user","Question",status="failed"),ChatMessage("a","assistant","Orphan answer"),ChatMessage("next","user","Still sending",status="sending"))
        assertTrue(chatLibraryItems("conversation",turns).isEmpty())
    }
    @Test fun followUpAnswersArePairedWithTheirOwnQuestionAndDeduplicated(){
        val first=ChatMessage("q1","user","2+2?",sequence=0)
        val a=ChatMessage("a1","assistant","4",sequence=1)
        val second=ChatMessage("q2","user","Multiply by 3",sequence=2)
        val b=ChatMessage("a2","assistant","12",sequence=3)
        val items=chatLibraryItems("conversation",listOf(first,a,second,b,b))
        assertEquals(2,items.size);assertEquals("Multiply by 3",items.last().text);assertEquals("12",items.last().solution["answer"])
    }
    @Test fun searchIncludesTheAnswerAndIgnoresVietnameseDiacritics(){
        val item=StudyItem("item","Câu hỏi","MATHEMATICS",0,true,mapOf("answer" to "Phương trình bậc hai"))
        assertEquals(listOf(item),LibraryFilter(query="phuong trinh",subject="MATHEMATICS",bookmarked=true).apply(listOf(item)))
        assertTrue(LibraryFilter(subject="PHYSICS").apply(listOf(item)).isEmpty())
        assertTrue(LibraryFilter(bookmarked=true).apply(listOf(item.copy(bookmarked=false))).isEmpty())
    }
}
