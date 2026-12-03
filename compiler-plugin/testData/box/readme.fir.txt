FILE: readme.kt
    @R|io/github/amplextro/akord/Ruleset|() public final object Chars : R|kotlin/Any| {
        private constructor(): R|Chars| {
            super<R|kotlin/Any|>()
        }

        public final fun digit(): R|io/github/amplextro/akord/Rule| {
            ^digit R|io/github/amplextro/akord/charIn|(Char(0).R|kotlin/Char.rangeTo|(Char(9)))
        }

    }
    @R|io/github/amplextro/akord/Grammar|() public final object Version : R|kotlin/Any| {
        private constructor(): R|Version| {
            super<R|kotlin/Any|>()
        }

        @R|io/github/amplextro/akord/Start|() public final fun version(): R|io/github/amplextro/akord/Rule| {
            ^version this@R|/Version|.R|/Version.major|().R|io/github/amplextro/akord/plus|(R|io/github/amplextro/akord/lit|(Char(.))).R|io/github/amplextro/akord/plus|(this@R|/Version|.R|/Version.minor|()).R|io/github/amplextro/akord/plus|(R|io/github/amplextro/akord/opt|(R|io/github/amplextro/akord/lit|(Char(-)).R|io/github/amplextro/akord/plus|(this@R|/Version|.R|/Version.label|())))
        }

        public final fun major(): R|io/github/amplextro/akord/Rule| {
            ^major this@R|/Version|.R|/Version.number|()
        }

        public final fun minor(): R|io/github/amplextro/akord/Rule| {
            ^minor this@R|/Version|.R|/Version.number|()
        }

        public final fun label(): R|io/github/amplextro/akord/Rule| {
            ^label R|io/github/amplextro/akord/some|(R|io/github/amplextro/akord/charIn|(Char(a).R|kotlin/Char.rangeTo|(Char(z))).R|io/github/amplextro/akord/or|(Q|Chars|.R|/Chars.digit|()))
        }

        public final fun number(): R|io/github/amplextro/akord/Rule| {
            ^number R|io/github/amplextro/akord/lit|(Char(0)).R|io/github/amplextro/akord/or|(R|io/github/amplextro/akord/charIn|(Char(1).R|kotlin/Char.rangeTo|(Char(9))).R|io/github/amplextro/akord/plus|(R|io/github/amplextro/akord/many|(Q|Chars|.R|/Chars.digit|())))
        }

        public abstract interface Match : R|kotlin/Any| {
            public abstract val major: R|kotlin/String|
                public get(): R|kotlin/String|

            public abstract val minor: R|kotlin/String|
                public get(): R|kotlin/String|

            public abstract val label: R|kotlin/String?|
                public get(): R|kotlin/String?|

        }

        public final fun matches(input: R|kotlin/CharSequence|): R|kotlin/Boolean|

        public final fun matchEntire(input: R|kotlin/CharSequence|): R|Version.Match?|

    }
    @R|io/github/amplextro/akord/Grammar|(memoize = Boolean(true) [evaluated = Boolean(true)]) public final object Repeated : R|kotlin/Any| {
        private constructor(): R|Repeated| {
            super<R|kotlin/Any|>()
        }

        @R|io/github/amplextro/akord/Start|() public final fun all(): R|io/github/amplextro/akord/Rule| {
            ^all R|io/github/amplextro/akord/many|(R|io/github/amplextro/akord/ahead|(this@R|/Repeated|.R|/Repeated.run|()).R|io/github/amplextro/akord/plus|(this@R|/Repeated|.R|/Repeated.item|()))
        }

        public final fun run(): R|io/github/amplextro/akord/Rule| {
            ^run R|io/github/amplextro/akord/some|(this@R|/Repeated|.R|/Repeated.item|())
        }

        public final fun item(): R|io/github/amplextro/akord/Rule| {
            ^item R|io/github/amplextro/akord/charIn|(Char(a).R|kotlin/Char.rangeTo|(Char(z)))
        }

        public abstract interface Match : R|kotlin/Any| {
            public abstract val item: R|kotlin/collections/List<kotlin/String>|
                public get(): R|kotlin/collections/List<kotlin/String>|

        }

        public final fun matches(input: R|kotlin/CharSequence|): R|kotlin/Boolean|

        public final fun matchEntire(input: R|kotlin/CharSequence|): R|Repeated.Match?|

    }
    @R|io/github/amplextro/akord/Grammar|(memoize = Boolean(true) [evaluated = Boolean(true)]) public final object Recursive : R|kotlin/Any| {
        private constructor(): R|Recursive| {
            super<R|kotlin/Any|>()
        }

        @R|io/github/amplextro/akord/Start|() public final fun all(): R|io/github/amplextro/akord/Rule| {
            ^all R|io/github/amplextro/akord/many|(R|io/github/amplextro/akord/ahead|(this@R|/Recursive|.R|/Recursive.run|()).R|io/github/amplextro/akord/plus|(this@R|/Recursive|.R|/Recursive.item|()))
        }

        public final fun run(): R|io/github/amplextro/akord/Rule| {
            ^run this@R|/Recursive|.R|/Recursive.item|().R|io/github/amplextro/akord/plus|(R|io/github/amplextro/akord/opt|(this@R|/Recursive|.R|/Recursive.run|()))
        }

        public final fun item(): R|io/github/amplextro/akord/Rule| {
            ^item R|io/github/amplextro/akord/charIn|(Char(a).R|kotlin/Char.rangeTo|(Char(z)))
        }

        public abstract interface Match : R|kotlin/Any| {
            public abstract val item: R|kotlin/collections/List<kotlin/String>|
                public get(): R|kotlin/collections/List<kotlin/String>|

        }

        public final fun matches(input: R|kotlin/CharSequence|): R|kotlin/Boolean|

        public final fun matchEntire(input: R|kotlin/CharSequence|): R|Recursive.Match?|

    }
    public final fun box(): R|kotlin/String| {
        when () {
            Q|Version|.R|/Version.matches|(String(1.20)).R|kotlin/Boolean.not|() ->  {
                ^box String(1.20 should match)
            }
        }

        when () {
            !=(Q|Version|.R|/Version.matchEntire|(String(1.20-rc1))?.{ $subj$.R|/Version.Match.label| }, String(rc1)) ->  {
                ^box String(label should be rc1)
            }
        }

        when () {
            Q|Version|.R|/Version.matches|(String(01.2)) ->  {
                ^box String(01.2 should not match)
            }
        }

        lval letters: R|kotlin/String| = String(abcdefghij).R|kotlin/text/repeat|(Int(20))
        lval expected: R|kotlin/collections/List<kotlin/String>| = R|<local>/letters|.R|kotlin/text/map|<R|kotlin/String|>(<L> = map@fun <anonymous>(it: R|kotlin/Char|): R|kotlin/String| <inline=Inline, kind=UNKNOWN>  {
            ^ R|<local>/it|.R|kotlin/Char.toString|()
        }
        )
        when () {
            !=(Q|Repeated|.R|/Repeated.matchEntire|(R|<local>/letters|)?.{ $subj$.R|/Repeated.Match.item| }, R|<local>/expected|) ->  {
                ^box String(Repeated should capture every item once)
            }
        }

        when () {
            !=(Q|Recursive|.R|/Recursive.matchEntire|(R|<local>/letters|)?.{ $subj$.R|/Recursive.Match.item| }, R|<local>/expected|) ->  {
                ^box String(Recursive should capture every item once)
            }
        }

        when () {
            Q|Repeated|.R|/Repeated.matches|(String(ab1)) || Q|Recursive|.R|/Recursive.matches|(String(ab1)) ->  {
                ^box String(ab1 should not match)
            }
        }

        ^box String(OK)
    }
