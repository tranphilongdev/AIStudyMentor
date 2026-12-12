package com.aistudementor.mentor

import com.aistudementor.R
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Owner-scoped encrypted offline projection; no credentials, score keys or plaintext history. */
class PrivateCache(private val context:Context,private val namespace:String) {
    private fun text(id:Int,vararg args:Any?)=AppLanguage.getString(context,id,*args)
    private fun name(uid:String)=MessageDigest.getInstance("SHA-256").digest("${namespace}:${uid}".toByteArray()).joinToString(""){"%02x".format(it)}
    private fun key():SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        return (store.getKey("mentor-private-cache-v1",null) as? SecretKey)?:KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{init(KeyGenParameterSpec.Builder("mentor-private-cache-v1",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())}.generateKey()
    }
    private fun file(uid:String,part:String)=File(context.noBackupFilesDir,"mentor-${name(uid)}-${part}.bin")
    @Synchronized fun write(uid:String,part:String,bytes:ByteArray){val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());val payload=c.iv+c.doFinal(bytes);val target=file(uid,part);val temporary=File(target.path+".tmp");temporary.writeBytes(payload);check(temporary.renameTo(target)){text(R.string.text_unable_to_save_offline_data)}}
    fun read(uid:String,part:String):ByteArray?=runCatching{val raw=file(uid,part).readBytes();val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,raw.copyOfRange(0,12)));c.doFinal(raw.copyOfRange(12,raw.size))}.getOrNull()
    fun save(uid:String,items:List<StudyItem>){val data=JSONArray();items.forEach{data.put(JSONObject().put("id",it.id).put("text",it.text).put("subject",it.subject).put("createdAt",it.createdAt).put("bookmarked",it.bookmarked).put("imagePath",it.imagePath).put("solution",JSONObject(it.solution)))};write(uid,"history",data.toString().toByteArray())}
    fun load(uid:String):List<StudyItem> = read(uid,"history")?.let{runCatching{val a=JSONArray(String(it));(0 until a.length()).map{n->val o=a.getJSONObject(n);StudyItem(o.getString("id"),o.getString("text"),o.getString("subject"),o.getLong("createdAt"),o.optBoolean("bookmarked"),o.getJSONObject("solution").toMap(),o.optString("imagePath").takeUnless{p->p.isBlank()||p=="null"})}}.getOrDefault(emptyList())}?:emptyList()
}
fun JSONObject.toMap():Map<String,Any?> = keys().asSequence().associateWith{key->jsonValue(get(key))}
private fun jsonValue(value:Any?):Any?=when(value){JSONObject.NULL->null;is JSONObject->value.toMap();is JSONArray->(0 until value.length()).map{jsonValue(value.get(it))};else->value}
