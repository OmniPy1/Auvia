package dev.auvia

import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test

class ResponseTextTest {
    @Test fun separatesHeadingAndList() {
        val source = "## Topic\n\n- One\n* Two\n3. Three"
        assertEquals(listOf(ReplyBlock.Prose("Topic", 2), ReplyBlock.Prose("• One\n• Two\n3. Three")),
            responseBlocks(source))
    }

    @Test fun stylesInlineTokensAndKeepsLinkTextLiteral() {
        val literal = "<img src='https://example.org'> [open](https://example.org)"
        val result = inlineText("**Hello** `world` " + literal, Color.Blue)
        assertEquals("Hello world " + literal, result.text)
        assertEquals(2, result.spanStyles.size)
        assertTrue(result.getStringAnnotations(0, result.length).isEmpty())
    }

    @Test fun codeIsInertAndRetainsWhitespace() {
        val body = "  val n = 12\n  // **Keep** `this`"
        val block = responseBlocks("```kotlin\n" + body + "\n```").single()
        assertEquals(ReplyBlock.Code("kotlin", body), block)
        val syntax = coloredCode(body, Color.Blue, Color.Green)
        assertEquals(body, syntax.text)
        assertEquals(3, syntax.spanStyles.size)
    }

    @Test fun recognizesTablesButKeepsIrregularInput() {
        val source = "| Key | Name |\n| --- | :---: |\n| 1 | Hello |\nAfter"
        val expected = ReplyBlock.Table(listOf(listOf("Key","Name"), listOf("1","Hello")))
        assertEquals(listOf(expected, ReplyBlock.Prose("After")), responseBlocks(source))
        val prose = "A | B\nnot a table"
        assertEquals(ReplyBlock.Prose(prose), responseBlocks(prose).single())
    }

    @Test fun plainTextFallbackPreservesIncompleteAndVeryLargeResponses() {
        listOf("```js\nfunction unfinished", "x".repeat(33000), "# title\n".repeat(180)).forEach {
            assertEquals(ReplyBlock.Literal(it), responseBlocks(it).single())
        }
        assertEquals("Hello bold", settledReply("Hello **bold"))
        assertEquals("Hello **bold**", settledReply("Hello **bold**"))
        assertEquals("Before", settledReply("Before\n```kotlin\nfun unfinished"))
    }
}
