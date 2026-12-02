package com.pestphp.pest.structureView

import com.intellij.ide.structureView.StructureViewExtension
import com.intellij.ide.structureView.StructureViewTreeElement
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiElement
import com.jetbrains.php.lang.psi.PhpFile
import com.pestphp.pest.getTopLevelPestTests
import org.jetbrains.annotations.ApiStatus

/**
 * Extends the structure view, so we can include all
 * the pest tests in it.
 */
@ApiStatus.Internal
class PestStructureViewExtension : StructureViewExtension {
    override fun getType(): Class<out PsiElement> {
        return PhpFile::class.java
    }

    override fun getChildren(parent: PsiElement?): Array<StructureViewTreeElement> {
        if (parent !is PhpFile) {
            return arrayOf()
        }
        return parent.getTopLevelPestTests()
            .map { PestStructureViewElement(it) }
            .toTypedArray()
    }

    override fun getCurrentEditorElement(editor: Editor?, parent: PsiElement?): Any? {
        return null
    }
}
