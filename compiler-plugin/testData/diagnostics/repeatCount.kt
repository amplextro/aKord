// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

val n = 3

@Grammar
object Counts {
    @Start
    fun start(): Rule = ok() + bad()

    fun ok(): Rule = d() * 4 + d() * (2..4) + d() * (0..1) + d() * (2..<5) + d() * (0..<2) + opt(d()) * 3

    fun bad(): Rule = d() * <!INVALID_REPEAT_COUNT!>0<!> + d() * <!INVALID_REPEAT_COUNT!>n<!> + d() * (<!INVALID_REPEAT_COUNT!>4..2<!>) + d() * (<!INVALID_REPEAT_COUNT!>0..0<!>) + d() * (<!INVALID_REPEAT_COUNT!>2..<2<!>) + d() * (<!INVALID_REPEAT_COUNT!>0..<1<!>) + d() * (<!INVALID_REPEAT_COUNT!>1 until 3<!>) + d() * <!INVALID_REPEAT_COUNT!>-1<!>

    fun d(): Rule = charIn('0'..'9')
}
