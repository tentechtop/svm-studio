package studio.svm.idea

import com.intellij.lexer.Lexer
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.openapi.editor.HighlighterColors
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.fileTypes.SyntaxHighlighter
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.tree.IElementType

class SvmAsmSyntaxHighlighterFactory : SyntaxHighlighterFactory() {
    override fun getSyntaxHighlighter(project: Project?, virtualFile: VirtualFile?): SyntaxHighlighter {
        return SvmSyntaxHighlighter(SvmSourceMode.ASM)
    }
}

class SoldySyntaxHighlighterFactory : SyntaxHighlighterFactory() {
    override fun getSyntaxHighlighter(project: Project?, virtualFile: VirtualFile?): SyntaxHighlighter {
        return SvmSyntaxHighlighter(SvmSourceMode.SOLDY)
    }
}

class SvmSyntaxHighlighter(private val mode: SvmSourceMode) : SyntaxHighlighterBase() {
    override fun getHighlightingLexer(): Lexer = SvmWordLexer(mode)

    override fun getTokenHighlights(tokenType: IElementType?): Array<TextAttributesKey> {
        return when (tokenType) {
            SvmTokenTypes.ASM_OPCODE -> pack(OPCODE)
            SvmTokenTypes.ASM_REGISTER -> pack(REGISTER)
            SvmTokenTypes.ASM_SYSCALL -> pack(SYSCALL)
            SvmTokenTypes.ASM_LABEL -> pack(LABEL)
            SvmTokenTypes.ASM_NUMBER -> pack(NUMBER)
            SvmTokenTypes.ASM_STRING -> pack(STRING)
            SvmTokenTypes.ASM_COMMENT -> pack(COMMENT)
            SvmTokenTypes.ASM_IDENTIFIER -> pack(IDENTIFIER)
            SvmTokenTypes.ASM_PUNCTUATION -> pack(PUNCTUATION)
            SvmTokenTypes.SOLDY_KEYWORD -> pack(KEYWORD)
            SvmTokenTypes.SOLDY_TYPE -> pack(TYPE)
            SvmTokenTypes.SOLDY_NUMBER -> pack(NUMBER)
            SvmTokenTypes.SOLDY_STRING -> pack(STRING)
            SvmTokenTypes.SOLDY_COMMENT -> pack(COMMENT)
            SvmTokenTypes.SOLDY_IDENTIFIER -> pack(IDENTIFIER)
            SvmTokenTypes.SOLDY_PUNCTUATION -> pack(PUNCTUATION)
            else -> TextAttributesKey.EMPTY_ARRAY
        }
    }

    companion object {
        private val OPCODE = TextAttributesKey.createTextAttributesKey(
            "SVM_ASM_OPCODE",
            DefaultLanguageHighlighterColors.KEYWORD
        )
        private val REGISTER = TextAttributesKey.createTextAttributesKey(
            "SVM_ASM_REGISTER",
            DefaultLanguageHighlighterColors.INSTANCE_FIELD
        )
        private val SYSCALL = TextAttributesKey.createTextAttributesKey(
            "SVM_ASM_SYSCALL",
            DefaultLanguageHighlighterColors.FUNCTION_CALL
        )
        private val LABEL = TextAttributesKey.createTextAttributesKey(
            "SVM_ASM_LABEL",
            DefaultLanguageHighlighterColors.LABEL
        )
        private val KEYWORD = TextAttributesKey.createTextAttributesKey(
            "SOLDY_KEYWORD",
            DefaultLanguageHighlighterColors.KEYWORD
        )
        private val TYPE = TextAttributesKey.createTextAttributesKey(
            "SOLDY_TYPE",
            DefaultLanguageHighlighterColors.CLASS_NAME
        )
        private val NUMBER = TextAttributesKey.createTextAttributesKey(
            "SVM_NUMBER",
            DefaultLanguageHighlighterColors.NUMBER
        )
        private val STRING = TextAttributesKey.createTextAttributesKey(
            "SVM_STRING",
            DefaultLanguageHighlighterColors.STRING
        )
        private val COMMENT = TextAttributesKey.createTextAttributesKey(
            "SVM_COMMENT",
            DefaultLanguageHighlighterColors.LINE_COMMENT
        )
        private val IDENTIFIER = TextAttributesKey.createTextAttributesKey(
            "SVM_IDENTIFIER",
            HighlighterColors.TEXT
        )
        private val PUNCTUATION = TextAttributesKey.createTextAttributesKey(
            "SVM_PUNCTUATION",
            DefaultLanguageHighlighterColors.OPERATION_SIGN
        )
    }
}
