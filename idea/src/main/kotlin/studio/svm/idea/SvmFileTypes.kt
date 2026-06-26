package studio.svm.idea

import com.intellij.lang.Language
import com.intellij.openapi.fileTypes.LanguageFileType
import javax.swing.Icon

object SvmAsmLanguage : Language("SVMASM")

object SoldyLanguage : Language("SOLDY")

class SvmAsmFileType private constructor() : LanguageFileType(SvmAsmLanguage) {
    override fun getName(): String = "SVM Assembly"

    override fun getDescription(): String = "SVM assembly contract"

    override fun getDefaultExtension(): String = "svmasm"

    override fun getIcon(): Icon? = null

    companion object {
        @JvmField
        val INSTANCE = SvmAsmFileType()
    }
}

class SoldyFileType private constructor() : LanguageFileType(SoldyLanguage) {
    override fun getName(): String = "Soldy"

    override fun getDescription(): String = "Soldy contract source for SVM"

    override fun getDefaultExtension(): String = "soldy"

    override fun getIcon(): Icon? = null

    companion object {
        @JvmField
        val INSTANCE = SoldyFileType()
    }
}
