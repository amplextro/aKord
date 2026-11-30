// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Ruleset
object WithStart {
    @Start
    fun <!START_IN_RULESET!>entry<!>(): Rule = lit('s')
}

// 入口がなくても、規則そのものの検査は @Grammar と同じ
@Ruleset
object StillChecked {
    fun spaces(): Rule = many(<!NULLABLE_REPETITION!>opt(lit(' '))<!>)
}

@Grammar
@Ruleset
<!GRAMMAR_AND_RULESET!>object Both<!> {
    @Start
    fun entry(): Rule = lit('s')
}

@Grammar
<!NOT_AN_OBJECT!>class NotAnObject<!> {
    @Start
    fun entry(): Rule = lit('s')
}

<!NOT_AN_OBJECT!>@Ruleset
interface NotAnObjectEither<!>
