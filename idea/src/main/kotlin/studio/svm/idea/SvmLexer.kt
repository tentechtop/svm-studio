package studio.svm.idea

import com.intellij.lexer.LexerBase
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType

enum class SvmSourceMode {
    ASM,
    SOLDY
}

object SvmTokenTypes {
    val ASM_OPCODE = IElementType("SVM_ASM_OPCODE", SvmAsmLanguage)
    val ASM_REGISTER = IElementType("SVM_ASM_REGISTER", SvmAsmLanguage)
    val ASM_SYSCALL = IElementType("SVM_ASM_SYSCALL", SvmAsmLanguage)
    val ASM_LABEL = IElementType("SVM_ASM_LABEL", SvmAsmLanguage)
    val ASM_NUMBER = IElementType("SVM_ASM_NUMBER", SvmAsmLanguage)
    val ASM_STRING = IElementType("SVM_ASM_STRING", SvmAsmLanguage)
    val ASM_COMMENT = IElementType("SVM_ASM_COMMENT", SvmAsmLanguage)
    val ASM_IDENTIFIER = IElementType("SVM_ASM_IDENTIFIER", SvmAsmLanguage)
    val ASM_PUNCTUATION = IElementType("SVM_ASM_PUNCTUATION", SvmAsmLanguage)

    val SOLDY_KEYWORD = IElementType("SOLDY_KEYWORD", SoldyLanguage)
    val SOLDY_TYPE = IElementType("SOLDY_TYPE", SoldyLanguage)
    val SOLDY_NUMBER = IElementType("SOLDY_NUMBER", SoldyLanguage)
    val SOLDY_STRING = IElementType("SOLDY_STRING", SoldyLanguage)
    val SOLDY_COMMENT = IElementType("SOLDY_COMMENT", SoldyLanguage)
    val SOLDY_IDENTIFIER = IElementType("SOLDY_IDENTIFIER", SoldyLanguage)
    val SOLDY_PUNCTUATION = IElementType("SOLDY_PUNCTUATION", SoldyLanguage)
}

class SvmWordLexer(private val mode: SvmSourceMode) : LexerBase() {
    private var bufferSequence: CharSequence = ""
    private var bufferEndOffset: Int = 0
    private var tokenStartOffset: Int = 0
    private var tokenEndOffset: Int = 0
    private var currentTokenType: IElementType? = null

    override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
        bufferSequence = buffer
        bufferEndOffset = endOffset
        tokenStartOffset = startOffset
        tokenEndOffset = startOffset
        currentTokenType = null
        advance()
    }

    override fun getState(): Int = 0

    override fun getTokenType(): IElementType? = currentTokenType

    override fun getTokenStart(): Int = tokenStartOffset

    override fun getTokenEnd(): Int = tokenEndOffset

    override fun advance() {
        tokenStartOffset = tokenEndOffset
        if (tokenStartOffset >= bufferEndOffset) {
            currentTokenType = null
            return
        }

        val current = bufferSequence[tokenStartOffset]
        when {
            current.isWhitespace() -> scanWhitespace()
            isLineCommentStart(current) -> scanLineComment()
            isBlockCommentStart() -> scanBlockComment()
            current == '"' || current == '\'' -> scanString(current)
            current.isDigit() -> scanNumber()
            isIdentifierStart(current) -> scanIdentifier()
            else -> scanPunctuation()
        }
    }

    override fun getBufferSequence(): CharSequence = bufferSequence

    override fun getBufferEnd(): Int = bufferEndOffset

    private fun scanWhitespace() {
        var cursor = tokenStartOffset + 1
        while (cursor < bufferEndOffset && bufferSequence[cursor].isWhitespace()) {
            cursor++
        }
        tokenEndOffset = cursor
        currentTokenType = TokenType.WHITE_SPACE
    }

    private fun scanLineComment() {
        var cursor = tokenStartOffset + 1
        while (cursor < bufferEndOffset && bufferSequence[cursor] != '\n') {
            cursor++
        }
        tokenEndOffset = cursor
        currentTokenType = if (mode == SvmSourceMode.ASM) SvmTokenTypes.ASM_COMMENT else SvmTokenTypes.SOLDY_COMMENT
    }

    private fun scanBlockComment() {
        var cursor = tokenStartOffset + 2
        while (cursor + 1 < bufferEndOffset && !(bufferSequence[cursor] == '*' && bufferSequence[cursor + 1] == '/')) {
            cursor++
        }
        tokenEndOffset = if (cursor + 1 < bufferEndOffset) cursor + 2 else bufferEndOffset
        currentTokenType = SvmTokenTypes.SOLDY_COMMENT
    }

    private fun scanString(quote: Char) {
        var cursor = tokenStartOffset + 1
        var escaping = false
        while (cursor < bufferEndOffset) {
            val current = bufferSequence[cursor]
            if (current == quote && !escaping) {
                cursor++
                break
            }
            escaping = current == '\\' && !escaping
            if (current != '\\') {
                escaping = false
            }
            cursor++
        }
        tokenEndOffset = cursor
        currentTokenType = if (mode == SvmSourceMode.ASM) SvmTokenTypes.ASM_STRING else SvmTokenTypes.SOLDY_STRING
    }

    private fun scanNumber() {
        var cursor = tokenStartOffset + 1
        while (cursor < bufferEndOffset && isNumberPart(bufferSequence[cursor])) {
            cursor++
        }
        tokenEndOffset = cursor
        currentTokenType = if (mode == SvmSourceMode.ASM) SvmTokenTypes.ASM_NUMBER else SvmTokenTypes.SOLDY_NUMBER
    }

    private fun scanIdentifier() {
        var cursor = tokenStartOffset + 1
        while (cursor < bufferEndOffset && isIdentifierPart(bufferSequence[cursor])) {
            cursor++
        }
        if (mode == SvmSourceMode.ASM && cursor < bufferEndOffset && bufferSequence[cursor] == ':') {
            cursor++
        }
        tokenEndOffset = cursor
        currentTokenType = classifyIdentifier(bufferSequence.subSequence(tokenStartOffset, tokenEndOffset).toString())
    }

    private fun scanPunctuation() {
        tokenEndOffset = tokenStartOffset + 1
        currentTokenType = if (mode == SvmSourceMode.ASM) SvmTokenTypes.ASM_PUNCTUATION else SvmTokenTypes.SOLDY_PUNCTUATION
    }

    private fun classifyIdentifier(value: String): IElementType {
        if (mode == SvmSourceMode.SOLDY) {
            return classifySoldyIdentifier(value)
        }
        val normalized = value.trimEnd(':').lowercase()
        if (value.endsWith(":")) {
            return SvmTokenTypes.ASM_LABEL
        }
        if (ASM_OPCODES.contains(normalized)) {
            return SvmTokenTypes.ASM_OPCODE
        }
        if (SYS_CALLS.contains(normalized)) {
            return SvmTokenTypes.ASM_SYSCALL
        }
        if (REGISTER_PATTERN.matches(normalized)) {
            return SvmTokenTypes.ASM_REGISTER
        }
        return SvmTokenTypes.ASM_IDENTIFIER
    }

    private fun classifySoldyIdentifier(value: String): IElementType {
        val normalized = value.lowercase()
        if (SOLDY_KEYWORDS.contains(normalized)) {
            return SvmTokenTypes.SOLDY_KEYWORD
        }
        if (SOLDY_TYPES.contains(normalized)) {
            return SvmTokenTypes.SOLDY_TYPE
        }
        return SvmTokenTypes.SOLDY_IDENTIFIER
    }

    private fun isLineCommentStart(current: Char): Boolean {
        if (mode == SvmSourceMode.ASM) {
            return current == '#'
        }
        return current == '/' && tokenStartOffset + 1 < bufferEndOffset && bufferSequence[tokenStartOffset + 1] == '/'
    }

    private fun isBlockCommentStart(): Boolean {
        return mode == SvmSourceMode.SOLDY &&
            tokenStartOffset + 1 < bufferEndOffset &&
            bufferSequence[tokenStartOffset] == '/' &&
            bufferSequence[tokenStartOffset + 1] == '*'
    }

    private fun isIdentifierStart(value: Char): Boolean = value == '_' || value.isLetter()

    private fun isIdentifierPart(value: Char): Boolean = value == '_' || value.isLetterOrDigit()

    private fun isNumberPart(value: Char): Boolean {
        return value.isLetterOrDigit() || value == 'x' || value == 'X' || value == '_'
    }

    companion object {
        private val REGISTER_PATTERN = Regex("r\\d+")

        private val ASM_OPCODES = setOf(
            "data",
            "exit",
            "mov",
            "add",
            "sub",
            "mul",
            "div",
            "load",
            "store",
            "jmp",
            "jz",
            "jnz",
            "syscall"
        )

        private val SYS_CALLS = setOf(
            "log",
            "sol_log",
            "sha256",
            "sol_sha256",
            "set_return_data",
            "sol_set_return_data",
            "get_return_data",
            "sol_get_return_data",
            "get_clock",
            "sol_get_clock",
            "get_rent",
            "sol_get_rent",
            "create_program_address",
            "sol_create_program_address",
            "invoke",
            "sol_invoke",
            "invoke_signed",
            "sol_invoke_signed",
            "verify_schnorr",
            "zk_verify_schnorr",
            "get_account_data",
            "sol_get_account_data",
            "set_account_data",
            "sol_set_account_data",
            "privacy_execute",
            "sol_privacy_execute",
            "stake_pool_execute",
            "sol_stake_pool_execute",
            "asset_execute",
            "sol_asset_execute"
        )

        private val SOLDY_KEYWORDS = setOf(
            "contract",
            "fn",
            "let",
            "return",
            "if",
            "else",
            "while",
            "for",
            "true",
            "false",
            "emit",
            "require",
            "public",
            "private",
            "readonly",
            "storage"
        )

        private val SOLDY_TYPES = setOf(
            "address",
            "bool",
            "bytes",
            "string",
            "u8",
            "u16",
            "u32",
            "u64",
            "u128",
            "i32",
            "i64"
        )
    }
}
