// RUN_PIPELINE_TILL: FRONTEND
import io.github.amplextro.akord.*

@Grammar
object Direct {
    @Start
    fun expr(): Rule = <!LEFT_RECURSION!>expr()<!> + lit('+') + term() or term()

    fun term(): Rule = some(charIn('0'..'9'))
}

@Grammar
object Indirect {
    @Start
    fun a(): Rule = <!LEFT_RECURSION!>b()<!> + lit('x')

    fun b(): Rule = <!LEFT_RECURSION!>c()<!> or lit('y')

    fun c(): Rule = lit('z') + c() or <!LEFT_RECURSION!>a()<!> + lit('z')
}

@Grammar
object HiddenBehindNullable {
    // sign() can match empty, so the following expr() is also called "at a position where nothing has been consumed yet"
    @Start
    fun expr(): Rule = sign() + <!LEFT_RECURSION!>expr()<!> + lit('!') or lit('0')

    fun sign(): Rule = opt(lit('-'))
}

@Grammar
object NotLeftRecursive {
    // Recursion that comes back after consuming a parenthesis is fine
    @Start
    fun expr(): Rule = lit('(') + expr() + lit(')') or lit('x')
}
