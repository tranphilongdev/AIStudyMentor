package com.aistudementor.mentor

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aistudementor.R
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile

@RunWith(AndroidJUnit4::class)
class ImageProcessorTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().context
    private fun uri(name:String)=Uri.parse("content://com.aistudementor.test.images/$name")
    @Test fun validLargeImageIsResizedAndReencodedAsJpeg()=runBlocking{
        val result=ImageProcessor.read(context,uri("valid"))
        assertTrue(result.size<=4*1024*1024)
        assertEquals(0xff,result[0].toInt() and 255);assertEquals(0xd8,result[1].toInt() and 255)
        val bitmap=BitmapFactory.decodeByteArray(result,0,result.size)
        assertTrue(maxOf(bitmap.width,bitmap.height)<=2048);bitmap.recycle()
    }
    @Test fun corruptImageIsRejected()=runBlocking{reject("corrupt",AppLanguage.getString(context,R.string.text_invalid_image))}
    @Test fun oversizeOriginalIsRejected()=runBlocking{reject("oversize","10 MB")}
    @Test fun unsupportedMimeIsRejected()=runBlocking{reject("unsupported","JPEG")}
    private suspend fun reject(name:String,message:String){
        try{ImageProcessor.read(context,uri(name));fail("Invalid image was accepted")}
        catch(e:IllegalArgumentException){assertTrue(e.message.orEmpty().contains(message))}
    }
}
