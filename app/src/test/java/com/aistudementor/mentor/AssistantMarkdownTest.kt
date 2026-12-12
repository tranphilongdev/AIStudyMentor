package com.aistudementor.mentor

import org.junit.Assert.*
import org.junit.Test

class AssistantMarkdownTest {
    @Test fun inlineFormulaFromLegacyChatUsesRenderableDelimiters(){
        assertEquals("Kết quả: \$\$246\$\$.",prepareAssistantMarkdown("Kết quả: \$246\$."))
    }
    @Test fun columnAdditionBecomesOneMathBlock(){
        val input="\$\$\\begin{array}{r@{\\quad}}\n123\\\\\n+123\\\\\n\\hline\n246\n\\end{array}\$\$"
        val result=prepareAssistantMarkdown(input)
        assertTrue(result.startsWith("\n\n\$\$\n\\begin{array}"))
        assertTrue(result.contains("\\hline\n246"));assertTrue(result.endsWith("\\end{array}\n\$\$\n\n"))
    }
    @Test fun codeAndCurrencyAreNotTreatedAsMath(){
        val code="```sh\nprintf '\$HOME'\n```\nBiến `\$PATH` và giá \$5 hoặc \$10."
        assertEquals(code,prepareAssistantMarkdown(code))
    }
    @Test fun vietnameseCombiningAccentsAreNormalizedWithoutChangingWords(){
        assertEquals("Bước 1: Cộng các chữ số.",prepareAssistantMarkdown("Bước 1: Cộng các chữ số."))
    }
    @Test fun standardLatexDelimitersRetainTheFullExpression(){
        assertEquals("\$\$\\frac{1}{2}\$\$",prepareAssistantMarkdown("\\(\\frac{1}{2}\\)"))
        assertEquals("\n\n\$\$\nx² + y²\n\$\$\n\n",prepareAssistantMarkdown("\\[x² + y²\\]"))
    }
}
