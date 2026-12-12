package com.aistudementor.mentor.ui

import android.content.Context
import android.text.Spanned
import android.widget.TextView
import com.aistudementor.mentor.prepareAssistantMarkdown
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.inlineparser.MarkwonInlineParserPlugin
import java.util.concurrent.Executors

class AssistantMessageRenderer(context:Context) {
    private val textSize=TextView(context).apply{this.textSize=16f}.textSize
    private val markwon=Markwon.builder(context)
        .usePlugin(SoftBreakAddsNewLinePlugin.create())
        .usePlugin(MarkwonInlineParserPlugin.create())
        .usePlugin(JLatexMathPlugin.create(textSize){builder->
            builder.inlinesEnabled(true).executorService(mathExecutor)
        })
        .build()

    fun render(raw:String):Spanned=markwon.toMarkdown(prepareAssistantMarkdown(raw))
    fun bind(view:TextView,raw:String){markwon.setParsedMarkdown(view,render(raw))}

    companion object {private val mathExecutor=Executors.newFixedThreadPool(2)}
}
