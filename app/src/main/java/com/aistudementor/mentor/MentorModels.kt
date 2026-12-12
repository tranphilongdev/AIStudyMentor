package com.aistudementor.mentor

import android.content.Context
import com.aistudementor.R

data class LearningProfile(val displayName:String="",val educationLevel:String="HIGH_SCHOOL",val explanationStyle:String="STEP_BY_STEP",val subjects:List<String> = emptyList(),val onboardingCompleted:Boolean=false)
data class StudyItem(val id:String,val text:String,val subject:String,val createdAt:Long,val bookmarked:Boolean,val solution:Map<String,Any?>,val imagePath:String?=null,val source:String="question",val conversationId:String?=null,val localImageId:String?=null,val hasImage:Boolean=imagePath!=null)

val subjectCodes=setOf("MATHEMATICS","PHYSICS","CHEMISTRY","BIOLOGY","HISTORY","GEOGRAPHY","LITERATURE","ENGLISH","COMPUTER_SCIENCE","ECONOMICS","OTHER")
data class Quota(val remaining:Int,val limit:Int,val resetAt:Long)
data class RequestState(val id:String,val status:String,val kind:String="answer",val error:String?=null)
data class MentorState(val uid:String?=null,val profile:LearningProfile?=null,val items:List<StudyItem> = emptyList(),val quota:Quota?=null,val progress:Map<String,Any?> = emptyMap(),val busy:Boolean=false,val error:String?=null,val notice:String?=null,val offline:Boolean=false,val hasMore:Boolean=true,val request:RequestState?=null,val detail:StudyItem?=null,val quiz:Map<String,Any?>?=null,val inbox:List<Map<String,Any?>> = emptyList(),val syncing:Boolean=false,val historyComplete:Boolean=false,val syncMessage:String="")
private fun labels(context:Context,vararg values:Pair<String,Int>)=
    values.associateTo(linkedMapOf()){(key,id)->key to context.getString(id)}
fun localizedSubjects(context:Context)=labels(context,
    "MATHEMATICS" to R.string.mathematics,"PHYSICS" to R.string.physics,
    "CHEMISTRY" to R.string.chemistry,"BIOLOGY" to R.string.biology,
    "HISTORY" to R.string.history,"GEOGRAPHY" to R.string.geography,
    "LITERATURE" to R.string.literature,"ENGLISH" to R.string.english,
    "COMPUTER_SCIENCE" to R.string.computer_science,"ECONOMICS" to R.string.economics,
    "OTHER" to R.string.text_other)
fun localizedLevels(context:Context)=labels(context,
    "MIDDLE_SCHOOL" to R.string.middle_school,"HIGH_SCHOOL" to R.string.high_school,"UNIVERSITY" to R.string.university)
fun localizedStyles(context:Context)=labels(context,
    "STEP_BY_STEP" to R.string.step_by_step,"CONCISE" to R.string.concise,"DETAILED" to R.string.detailed)
fun normalizedSearch(value:String)=java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"),"").replace('đ','d').replace('Đ','D').lowercase(java.util.Locale.ROOT).trim()
