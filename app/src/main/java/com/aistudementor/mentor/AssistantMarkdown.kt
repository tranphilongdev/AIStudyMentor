package com.aistudementor.mentor

import java.text.Normalizer

/** Adapt common AI math delimiters to the renderer without changing code or Vietnamese. */
fun prepareAssistantMarkdown(raw:String):String {
    val normalized=Normalizer.normalize(raw,Normalizer.Form.NFC).replace("\r\n","\n").replace('\r','\n')
    val fence="\$\$"
    return assistantMarkdownTokens.replace(normalized){match->
        when {
            match.groups[1]!=null->match.value
            match.groups[2]!=null->{
                val math=match.groupValues[2].trim()
                if(math.contains('\n')||math.startsWith("\\begin{"))"\n\n$fence\n$math\n$fence\n\n" else "$fence$math$fence"
            }
            match.groups[3]!=null->"\n\n$fence\n${match.groupValues[3].trim()}\n$fence\n\n"
            match.groups[4]!=null->"$fence${match.groupValues[4].trim()}$fence"
            else->"$fence${match.groupValues[5]}$fence"
        }
    }
}

private val assistantMarkdownTokens=Regex(
    "(```[\\s\\S]*?```|~~~[\\s\\S]*?~~~|`+[^`\\n]*`+)"+
        "|(?<!\\\\)\\$\\$([\\s\\S]*?)\\$\\$"+
        "|\\\\\\[([\\s\\S]*?)\\\\\\]"+
        "|\\\\\\(([\\s\\S]*?)\\\\\\)"+
        "|(?<!\\\\)\\$(?=\\S)([^$\\r\\n]*?\\S)\\$(?![0-9])"
)
