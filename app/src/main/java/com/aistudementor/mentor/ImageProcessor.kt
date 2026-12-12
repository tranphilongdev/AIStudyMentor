package com.aistudementor.mentor

import com.aistudementor.R
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.media.ExifInterface
import android.graphics.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream

object ImageProcessor {
    suspend fun read(context:Context,uri:Uri):ByteArray=withContext(Dispatchers.IO){
        require(context.contentResolver.getType(uri) in setOf("image/jpeg","image/png","image/webp")){AppLanguage.getString(context, R.string.text_only_jpeg_png_and_webp_images_are_supported)}
        val input=context.contentResolver.openInputStream(uri)?.use{stream->val output=ByteArrayOutputStream();val buffer=ByteArray(8192);while(true){val read=stream.read(buffer);if(read<0)break;require(output.size()+read<=10*1024*1024){AppLanguage.getString(context, R.string.text_the_original_image_exceeds_10_mb)};output.write(buffer,0,read)};output.toByteArray()}?:error(AppLanguage.getString(context, R.string.text_unable_to_read_the_image_alt))
        require(input.size<=10*1024*1024){AppLanguage.getString(context, R.string.text_the_original_image_exceeds_10_mb)}
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeByteArray(input,0,input.size,bounds)
        require(bounds.outWidth>0&&bounds.outHeight>0){AppLanguage.getString(context, R.string.text_invalid_image)}
        var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/sample>2048)sample*=2
        val decoded=BitmapFactory.decodeByteArray(input,0,input.size,BitmapFactory.Options().apply{inSampleSize=sample})?:error(AppLanguage.getString(context, R.string.text_unable_to_decode_the_image))
        val orientation=runCatching{ExifInterface(ByteArrayInputStream(input)).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL)}.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix=Matrix().apply{when(orientation){ExifInterface.ORIENTATION_FLIP_HORIZONTAL->setScale(-1f,1f);ExifInterface.ORIENTATION_ROTATE_180->setRotate(180f);ExifInterface.ORIENTATION_FLIP_VERTICAL->{setRotate(180f);postScale(-1f,1f)};ExifInterface.ORIENTATION_TRANSPOSE->{setRotate(90f);postScale(-1f,1f)};ExifInterface.ORIENTATION_ROTATE_90->setRotate(90f);ExifInterface.ORIENTATION_TRANSVERSE->{setRotate(-90f);postScale(-1f,1f)};ExifInterface.ORIENTATION_ROTATE_270->setRotate(-90f)}}
        val upright=if(matrix.isIdentity)decoded else Bitmap.createBitmap(decoded,0,0,decoded.width,decoded.height,matrix,true)
        val output=ByteArrayOutputStream();upright.compress(Bitmap.CompressFormat.JPEG,85,output);if(upright!==decoded)upright.recycle();decoded.recycle()
        output.toByteArray().also{require(it.size<=4*1024*1024){AppLanguage.getString(context, R.string.text_the_compressed_image_exceeds_4_mb_choose_a_smaller_image)}}
    }
}
