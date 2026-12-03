// A grammar nests its own Match to read a tree: each Match sees one level, and what is inside a nested Match belongs to that Match
import io.github.amplextro.akord.*

@Ruleset
object Chars {
    fun alpha(): Rule = charIn('a'..'z')
}

// The label is the node's own: the labels of the children are inside `child`, which is nested
@Grammar
object Tree {
    @Start
    fun node(): Rule = label() + opt(lit('(') + child() + many(lit(',') + child()) + lit(')'))

    fun label(): Rule = some(Chars.alpha())
    fun child(): Rule = node()

    interface Match {
        val label: String
        val child: List<Tree.Match>
    }
}

// Two nested rules: the right child of the left child is not a right child of this node
@Grammar
object Bin {
    @Start
    fun node(): Rule = label() + opt(lit('(') + left() + lit(',') + right() + lit(')'))

    fun label(): Rule = some(Chars.alpha())
    fun left(): Rule = node()
    fun right(): Rule = node()

    interface Match {
        val label: String
        val left: Bin.Match?
        val right: Bin.Match?
    }
}

// Two grammars that nest each other
@Grammar
object Item {
    @Start
    fun item(): Rule = name() + opt(lit('[') + list() + lit(']'))

    fun name(): Rule = some(Chars.alpha())
    fun list(): Rule = Items.items()

    interface Match {
        val name: String
        val list: Items.Match?
    }
}

@Grammar
object Items {
    @Start
    fun items(): Rule = entry() + many(lit(',') + entry())

    fun entry(): Rule = Item.item()

    interface Match {
        val entry: List<Item.Match>
    }
}

// The nested rule is called inside a rule captured as String: `args` is this call's own, and the calls inside it are in `arg`
@Grammar
object Call {
    @Start
    fun call(): Rule = name() + opt(args())

    fun name(): Rule = some(Chars.alpha())
    fun args(): Rule = lit('(') + arg() + many(lit(',') + arg()) + lit(')')
    fun arg(): Rule = call()

    interface Match {
        val call: String
        val name: String
        val args: String?
        val arg: List<Call.Match>
    }
}

// The atom of an inner level is not this level's: "(x)" has no atom of its own
@Grammar
object Paren {
    @Start
    fun expr(): Rule = atom() or lit('(') + inner() + lit(')')

    fun atom(): Rule = some(Chars.alpha())
    fun inner(): Rule = expr()

    interface Match {
        val atom: String?
        val inner: Paren.Match?
    }
}

// Only a nested rule hides what is inside it. Recursion by a plain call (the parentheses) still shows every level at once
@Grammar
object Mixed {
    @Start
    fun node(): Rule = label() + opt(lit('(') + node() + lit(')')) + opt(lit('[') + child() + lit(']'))

    fun label(): Rule = some(Chars.alpha())
    fun child(): Rule = node()

    interface Match {
        val label: List<String>
        val child: List<Mixed.Match>
    }
}

// Memoized: the first alternative matches the whole child and then fails at '!', so the second one gets the child from the memo.
// The records pushed again still know what is inside them
@Grammar(memoize = true)
object MemoTree {
    @Start
    fun node(): Rule = label() + lit('(') + child() + lit(')') + lit('!') or label() + opt(lit('(') + child() + lit(')'))

    fun label(): Rule = some(Chars.alpha())
    fun child(): Rule = node()

    interface Match {
        val label: String
        val child: MemoTree.Match?
    }
}

private fun Tree.Match.render(): String = if (child.isEmpty()) label else label + child.joinToString(",", "(", ")") { it.render() }

private fun Bin.Match.render(): String = label + (left?.let { "<" + it.render() + "|" + right?.render() + ">" } ?: "")

private fun Item.Match.render(): String = name + (list?.entry?.joinToString(",", "[", "]") { it.render() } ?: "")

private fun Paren.Match.depth(): Int = inner?.let { it.depth() + 1 } ?: 0

private fun MemoTree.Match.labels(): List<String> = listOf(label) + child?.labels().orEmpty()

private fun expect(name: String, actual: Any?, expected: Any?): String? =
    if (actual == expected) null else "$name: expected $expected but was $actual"

fun box(): String {
    val tree = Tree.matchEntire("a(b(c,d),e)") ?: return "Tree should match"
    val bin = Bin.matchEntire("a(b(c,d),e)") ?: return "Bin should match"
    val item = Item.matchEntire("a[b[c,d],e]") ?: return "Item should match"
    val call = Call.matchEntire("f(g(x),y)") ?: return "Call should match"
    val paren = Paren.matchEntire("((x))") ?: return "Paren should match"
    val mixed = Mixed.matchEntire("a(b[c])[d]") ?: return "Mixed should match"
    val memo = MemoTree.matchEntire("a(b(c))") ?: return "MemoTree should match"
    val problems = listOfNotNull(
        expect("tree label", tree.label, "a"),
        expect("tree children", tree.child.map { it.label }, listOf("b", "e")),
        expect("tree grandchildren", tree.child.map { node -> node.child.map { it.label } }, listOf(listOf("c", "d"), emptyList())),
        expect("tree", tree.render(), "a(b(c,d),e)"),
        expect("leaf", Tree.matchEntire("a")?.child, emptyList<Tree.Match>()),
        expect("bin", bin.render(), "a<b<c|d>|e>"),
        expect("bin right", bin.right?.label, "e"),
        expect("bin left right", bin.left?.right?.label, "d"),
        expect("items", item.render(), "a[b[c,d],e]"),
        expect("item entries", item.list?.entry?.map { it.name }, listOf("b", "e")),
        expect("call", call.call, "f(g(x),y)"),
        expect("call name", call.name, "f"),
        expect("call args", call.args, "(g(x),y)"),
        expect("call arg", call.arg.map { it.call }, listOf("g(x)", "y")),
        expect("inner call args", call.arg.map { it.args }, listOf("(x)", null)),
        expect("inner call arg", call.arg.first().arg.map { it.name }, listOf("x")),
        expect("paren atom", paren.atom, null),
        expect("paren depth", paren.depth(), 2),
        expect("paren innermost", paren.inner?.inner?.atom, "x"),
        expect("mixed labels", mixed.label, listOf("a", "b")),
        expect("mixed children", mixed.child.map { it.label }, listOf(listOf("c"), listOf("d"))),
        expect("memo", memo.labels(), listOf("a", "b", "c")),
        expect("memo child of child", memo.child?.child?.child, null),
    )
    return problems.joinToString("\n").ifEmpty { "OK" }
}
