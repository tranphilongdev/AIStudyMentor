package com.aistudementor.mentor

import com.aistudementor.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.tasks.await

/** Spark mode writes only owner preferences and clearly labelled user notes. No AI, score or role writes. */
class FreeCloudStore(private val db:FirebaseFirestore,private val auth:FirebaseAuth,private val context:android.content.Context){
    private fun text(id:Int,vararg args:Any?)=AppLanguage.getString(context,id,*args)
    suspend fun call(name:String,data:Map<String,Any?>,owner:String):Map<String,Any?> {
        val profile=db.document("users/${owner}")
        return when(name){
            "ensureProfile"->{db.runTransaction{tx->val old=tx.get(profile);if(!old.exists())tx.set(profile,mapOf("displayName" to (auth.currentUser?.displayName?.take(80)?.takeIf{it.isNotBlank()}?:text(R.string.text_student)),"educationLevel" to "HIGH_SCHOOL","explanationStyle" to "STEP_BY_STEP","subjects" to emptyList<String>(),"onboardingCompleted" to false,"createdAt" to FieldValue.serverTimestamp()))}.await();profile.get().await().data?:emptyMap()}
            "updateProfile"->{profile.update(data).await();profile.get().await().data?:emptyMap()}
            "saveNote"->{val id=data["requestId"] as String;val text=(data["text"] as? String).orEmpty().trim();require(text.isNotBlank()&&text.length<=8000){text(R.string.text_enter_a_question_between_1_and_8000_characters)};val ref=db.document("users/${owner}/notes/${id}");db.runTransaction{tx->val old=tx.get(ref);if(!old.exists())tx.set(ref,mapOf("text" to text,"subject" to (data["subjectHint"]?:"OTHER"),"createdAt" to FieldValue.serverTimestamp(),"bookmarked" to false,"source" to "user_note"))else require(old.getString("text")==text){text(R.string.text_this_note_id_is_already_used_for_different_content)}}.await();mapOf("id" to id)}
            "setBookmark"->{db.document("users/${owner}/notes/${data["questionId"]}").update("bookmarked",data["value"]).await();mapOf("ok" to true)}
            "updateLibraryItem"->{require(data["subject"] in subjectCodes&&data["bookmarked"] is Boolean);db.document("users/$owner/notes/${data["questionId"]}").update(mapOf("subject" to data["subject"],"bookmarked" to data["bookmarked"])).await();mapOf("ok" to true)}
            "getQuota"->mapOf("limit" to 0,"remaining" to 0,"resetAt" to 0L)
            "getLearningDashboard"->{val all=db.collection("users/${owner}/notes").get().await();val counts=all.documents.groupingBy{it.getString("subject")?:"OTHER"}.eachCount();mapOf("totalQuestions" to all.size(),"quizCount" to 0,"completedQuizCount" to 0,"averageScore" to null,"answered" to 0,"correct" to 0,"xp" to 0,"level" to 1,"nextLevelXp" to 100,"badges" to emptyList<Any>(),"subjects" to counts.entries.sortedByDescending{it.value}.map{mapOf("subject" to it.key,"count" to it.value)})}
            "recordActivity","recordReview","unregisterDevice"->mapOf("ok" to true)
            else->throw MentorApiException("FAILED_PRECONDITION",text(R.string.text_ai_quizzes_and_image_uploads_are_unavailable_in_this_cloud_plan))
        }
    }
}
