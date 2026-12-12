package com.aistudementor.mentor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.text.Spanned
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudementor.mentor.ui.AssistantMessageRenderer
import io.noties.markwon.image.AsyncDrawableSpan
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import ru.noties.jlatexmath.JLatexMathDrawable

@RunWith(AndroidJUnit4::class)
class AssistantMessageRendererTest {
    private fun render(raw:String):Spanned {
        var result:Spanned?=null
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync{result=AssistantMessageRenderer(instrumentation.targetContext).render(raw)}
        return result!!
    }
    @Test fun vietnameseHeadingsDoNotDisplayMarkdownMarkers(){
        val text=render("**Bước 1: Cộng các chữ số**\n\nKết quả: 246.")
        assertEquals("Bước 1: Cộng các chữ số\n\nKết quả: 246.",text.toString())
    }
    @Test fun screenshotMathIsCoveredByFormulaSpans(){
        val source="\$123 + 123 = ?\$\n\n**Bước 1: Viết phép tính theo hàng dọc**\n\$\$\\begin{array}{r@{\\quad}}\n123\\\\\n+123\\\\\n\\hline\n246\n\\end{array}\$\$\n\n**Kết quả:** \$246\$"
        val text=render(source)
        val formulas=text.getSpans(0,text.length,AsyncDrawableSpan::class.java)
        assertEquals(3,formulas.size)
        val arrayIndex=text.toString().indexOf("\\begin{array}")
        assertTrue(arrayIndex>=0)
        assertTrue(formulas.any{text.getSpanStart(it)<=arrayIndex&&text.getSpanEnd(it)>arrayIndex})
        assertFalse(text.toString().contains("**"));assertFalse(text.toString().contains('$'))
    }
    @Test fun additionArrayCanBeDrawnByNativeMathRenderer(){
        val formula="\\begin{array}{r@{\\quad}}123\\\\+123\\\\\\hline246\\end{array}"
        val drawable=JLatexMathDrawable.builder(formula).textSize(48f).color(Color.BLACK).build()
        assertTrue(drawable.intrinsicWidth>0);assertTrue(drawable.intrinsicHeight>0)
        val bitmap=Bitmap.createBitmap(drawable.intrinsicWidth,drawable.intrinsicHeight,Bitmap.Config.ARGB_8888)
        drawable.setBounds(0,0,bitmap.width,bitmap.height);drawable.draw(Canvas(bitmap))
        val pixels=IntArray(bitmap.width*bitmap.height);bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
        assertTrue(pixels.any{Color.alpha(it)>0});bitmap.recycle()
    }
}
