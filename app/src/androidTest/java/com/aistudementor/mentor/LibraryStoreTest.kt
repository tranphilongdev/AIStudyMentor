package com.aistudementor.mentor

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LibraryStoreTest {
    private fun cache(namespace:String)=PrivateCache(InstrumentationRegistry.getInstrumentation().targetContext,namespace)
    private fun item()=StudyItem(UUID.randomUUID().toString(),"2 + 3?","MATHEMATICS",1234,false,mapOf("answer" to "5"),source="chat_transcript",conversationId=UUID.randomUUID().toString())

    @Test fun chatAndOfflineBookmarkSurviveReopeningStoreWithoutDuplicates()=runBlocking{
        val namespace="library-test-${UUID.randomUUID()}";val store=LibraryStore(cache(namespace));val item=item()
        store.archive("a",listOf(item));store.update("a",item.id,bookmarked=true,subject="PHYSICS")
        val reopened=LibraryStore(cache(namespace))
        reopened.archive("a",listOf(item))
        val saved=reopened.load("a").single()
        assertEquals("5",saved.solution["answer"]);assertTrue(saved.bookmarked);assertEquals("PHYSICS",saved.subject)
        assertEquals(1,reopened.pending("a").size)
    }
    @Test fun remotePageCannotOverwriteUnsyncedChangesOrRemovePendingAnswer()=runBlocking{
        val store=LibraryStore(cache("library-test-${UUID.randomUUID()}"));val item=item()
        store.archive("a",listOf(item));store.update("a",item.id,bookmarked=true)
        assertTrue(store.mergeRemote("a",listOf(item)).single().bookmarked)
        assertEquals(item.id,store.mergeRemote("a",emptyList(),complete=true).single().id)
    }
    @Test fun syncAcknowledgementDoesNotDropAnEditMadeDuringTheRequest()=runBlocking{
        val store=LibraryStore(cache("library-test-${UUID.randomUUID()}"));val item=item()
        store.archive("a",listOf(item));val sent=store.pending("a").single()
        store.update("a",item.id,bookmarked=true)
        store.synced("a",sent);assertTrue(store.pending("a").single().bookmarked)
        store.synced("a",store.pending("a").single());assertTrue(store.pending("a").isEmpty())
    }
    @Test fun privateLibraryAndOutboxAreIsolatedByOwnerAndProject()=runBlocking{
        val namespace="library-test-${UUID.randomUUID()}";val store=LibraryStore(cache(namespace))
        store.archive("a",listOf(item()))
        assertTrue(store.load("b").isEmpty());assertTrue(store.pending("b").isEmpty())
        assertTrue(LibraryStore(cache(namespace+"-other-project")).load("a").isEmpty())
    }
    @Test fun importingOldChatDoesNotResetBookmarksAlreadySavedFromAnotherDevice()=runBlocking{
        val store=LibraryStore(cache("library-test-${UUID.randomUUID()}"));val item=item()
        store.archive("a",listOf(item))
        val cloud=item.copy(bookmarked=true,subject="PHYSICS")
        val result=store.mergeRemote("a",listOf(cloud)).single()
        assertTrue(result.bookmarked);assertEquals("PHYSICS",result.subject)
        assertTrue(store.pending("a").isEmpty())
    }
}
