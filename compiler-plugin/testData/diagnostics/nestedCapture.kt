// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Ruleset
object Chars {
    fun alpha(): Rule = charIn('a'..'z')

    interface Match {
        val alpha: String
    }
}

@Grammar
object Word {
    @Start
    fun word(): Rule = some(Chars.alpha())

    interface Match {
        val word: String
    }
}

@Grammar
object Sentence {
    @Start
    fun sentence(): Rule = first() + many(lit(' ') + rest()) + opt(lit(' ') + tail()) + lit('.') + punctuated()

    fun first(): Rule = Word.word()
    fun rest(): Rule = Word.word()
    fun tail(): Rule = Word.word()

    // Cannot be nested unless the body is exactly a call to a @Start rule
    fun punctuated(): Rule = Word.word() + lit('!')

    interface Match {
        val first: <!CAPTURE_TYPE_TOO_WIDE!>Word.Match?<!>
        val rest: List<Word.Match>
        val tail: <!CAPTURE_TYPE_TOO_NARROW!>Word.Match<!>
        val punctuated: <!INVALID_NESTED_CAPTURE!>Word.Match<!>
    }
}

// @Ruleset has no start rule, so it cannot be nested even if Match is written
@Grammar
object FromRuleset {
    @Start
    fun start(): Rule = letter()

    fun letter(): Rule = Chars.alpha()

    interface Match {
        val letter: <!INVALID_CAPTURE_TYPE!>Chars.Match<!>
        // The body is not a call to Word's @Start
        val start: <!INVALID_NESTED_CAPTURE!>List<Word.Match><!>
    }
}
