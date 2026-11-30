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

        ^box String(OK)
    }
