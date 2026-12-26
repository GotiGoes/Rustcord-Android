package app.rustcord.android

/** Syntax highlighting for fenced code blocks, following desktop RustCord's highlight.rs colours. */
object CodeHighlight {
    enum class Kind { KEYWORD, STRING, COMMENT, NUMBER, TYPE, FUNCTION, ADDED, REMOVED, META }

    data class Span(val start: Int, val end: Int, val kind: Kind)

    private fun words(s: String) = s.split(' ').toHashSet()

    private val RUST = words("as async await break const continue crate dyn else enum extern false fn for if impl in let loop match mod move mut pub ref return self Self static struct super trait true type unsafe use where while")
    private val JS = words("async await break case catch class const continue debugger default delete do else enum export extends false finally for from function if implements import in instanceof interface let new null of private protected public readonly return static super switch this throw true try type typeof undefined var void while with yield")
    private val PY = words("False None True and as assert async await break class continue def del elif else except finally for from global if import in is lambda nonlocal not or pass raise return try while with yield match case self")
    private val C = words("abstract auto bool break byte case catch char class const constexpr continue default delete do double else enum explicit extends extern false final finally float for foreach fun func go goto if implements import in inline int interface internal let long namespace new null nullptr object override package private protected public return short signed sizeof static string struct super switch synchronized template this throw throws true try typedef typename union unsigned using val var virtual void volatile when while")
    private val LUA = words("and break do else elseif end false for function goto if in local nil not or repeat return then true until while")
    private val SHELL = words("if then else elif fi for while until do done case esac function return in echo cd export local read set unset source sudo exit")
    private val SQL = words("select from where insert into values update set delete create table drop alter add join left right inner outer on group by order having limit offset union distinct as and or not null is in like between primary key foreign references index view count sum avg min max")
    private val DATA = words("true false null yes no")

    private data class Lang(
        val keywords: Set<String>,
        val line: List<String> = listOf("//"),
        val block: Pair<String, String>? = "/*" to "*/",
        val quotes: String = "\"'",
        val ignoreCase: Boolean = false
    )

    private fun langFor(tag: String): Lang? = when (tag.lowercase()) {
        "rust", "rs" -> Lang(RUST, quotes = "\"")
        "js", "javascript", "jsx", "ts", "typescript", "tsx" -> Lang(JS, quotes = "\"'`")
        "py", "python" -> Lang(PY, line = listOf("#"), block = null)
        "c", "h", "cpp", "c++", "hpp", "cs", "csharp", "java", "kt", "kotlin", "go", "golang", "swift", "php" -> Lang(C)
        "lua" -> Lang(LUA, line = listOf("--"), block = "--[[" to "]]")
        "sh", "bash", "shell", "zsh", "ps1", "powershell" -> Lang(SHELL, line = listOf("#"), block = null)
        "sql" -> Lang(SQL, line = listOf("--"), ignoreCase = true)
        "json" -> Lang(DATA, quotes = "\"")
        "yaml", "yml", "toml", "ini" -> Lang(DATA, line = listOf("#"), block = null)
        "css", "scss" -> Lang(emptySet(), line = emptyList())
        "html", "xml", "svg" -> Lang(emptySet(), line = emptyList(), block = "<!--" to "-->")
        else -> null
    }

    fun highlight(code: String, language: String): List<Span> {
        if (language.equals("diff", ignoreCase = true)) return diff(code)
        val lang = langFor(language) ?: return emptyList()
        val out = ArrayList<Span>()
        var i = 0
        val n = code.length
        while (i < n) {
            val c = code[i]
            val block = lang.block
            if (block != null && code.startsWith(block.first, i)) {
                val close = code.indexOf(block.second, i + block.first.length)
                val end = if (close < 0) n else close + block.second.length
                out.add(Span(i, end, Kind.COMMENT)); i = end
            } else if (lang.line.any { code.startsWith(it, i) }) {
                val nl = code.indexOf('\n', i)
                val end = if (nl < 0) n else nl
                out.add(Span(i, end, Kind.COMMENT)); i = end
            } else if (c in lang.quotes) {
                var j = i + 1
                while (j < n && code[j] != c && (code[j] != '\n' || c == '`')) {
                    if (code[j] == '\\') j++
                    j++
                }
                val end = if (j < n && code[j] == c) j + 1 else minOf(j, n)
                out.add(Span(i, end, Kind.STRING)); i = end
            } else if (c.isDigit()) {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '.' || code[j] == '_')) j++
                out.add(Span(i, j, Kind.NUMBER)); i = j
            } else if (c.isLetter() || c == '_') {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                val word = code.substring(i, j)
                val kind = when {
                    (if (lang.ignoreCase) word.lowercase() else word) in lang.keywords -> Kind.KEYWORD
                    j < n && code[j] == '(' -> Kind.FUNCTION
                    c.isUpperCase() && word.any { it.isLowerCase() } -> Kind.TYPE
                    else -> null
                }
                if (kind != null) out.add(Span(i, j, kind))
                i = j
            } else {
                i++
            }
        }
        return out
    }

    private fun diff(code: String): List<Span> {
        val out = ArrayList<Span>()
        var start = 0
        for (line in code.split('\n')) {
            val kind = when {
                line.startsWith("+") -> Kind.ADDED
                line.startsWith("-") -> Kind.REMOVED
                line.startsWith("@@") -> Kind.META
                else -> null
            }
            if (kind != null) out.add(Span(start, start + line.length, kind))
            start += line.length + 1
        }
        return out
    }

    data class AnsiRun(val start: Int, val end: Int, val foreground: Int?, val background: Int?, val bold: Boolean, val underline: Boolean)

    private val ANSI = Regex("\u001B\\[([0-9;]*)m")

    /** Removes ANSI escapes and returns the text with the SGR styles Discord supports. */
    fun parseAnsi(code: String): Pair<String, List<AnsiRun>> {
        val text = StringBuilder()
        val runs = ArrayList<AnsiRun>()
        var fg: Int? = null
        var bg: Int? = null
        var bold = false
        var underline = false
        var cursor = 0
        fun emit(to: Int) {
            if (to <= cursor) return
            val start = text.length
            text.append(code, cursor, to)
            if (fg != null || bg != null || bold || underline) runs.add(AnsiRun(start, text.length, fg, bg, bold, underline))
        }
        for (m in ANSI.findAll(code)) {
            emit(m.range.first)
            cursor = m.range.last + 1
            val codes = m.groupValues[1].split(';').map { it.toIntOrNull() ?: 0 }
            for (v in codes) when (v) {
                0 -> { fg = null; bg = null; bold = false; underline = false }
                1 -> bold = true
                4 -> underline = true
                in 30..37 -> fg = v
                in 40..47 -> bg = v
            }
        }
        emit(code.length)
        return text.toString() to runs
    }
}
