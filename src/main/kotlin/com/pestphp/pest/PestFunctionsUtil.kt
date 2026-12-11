@file:ApiStatus.Internal
package com.pestphp.pest

import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.jetbrains.php.PhpIndex
import com.jetbrains.php.lang.psi.elements.FieldReference
import com.jetbrains.php.lang.psi.elements.Function
import com.jetbrains.php.lang.psi.elements.FunctionReference
import com.jetbrains.php.lang.psi.elements.GroupStatement
import com.jetbrains.php.lang.psi.elements.MethodReference
import com.jetbrains.php.lang.psi.elements.PhpExpression
import com.jetbrains.php.lang.psi.elements.PhpNamespace
import com.jetbrains.php.lang.psi.elements.PhpPsiElement
import com.jetbrains.php.lang.psi.elements.Statement
import com.jetbrains.php.lang.psi.elements.impl.FunctionReferenceImpl
import com.jetbrains.php.lang.psi.resolve.types.PhpType
import org.jetbrains.annotations.ApiStatus

val PEST_CALL_TYPES: PhpType = PhpType.from(
    "\\Pest\\PendingCalls\\TestCall", // `it`, `test`, `to do`, `arch` — Pest >= 2.x
    "\\Pest\\PendingCalls\\DescribeCall", // `describe` — Pest >= 2.x
    "\\Pest\\PendingObjects\\TestCall" // `it`, `test`, `to do` — Pest 1.x
)

fun PsiElement?.isPestTestReference(isSmart: Boolean = false): Boolean {
    return when (this) {
        null -> false
        is MethodReference -> this.isPestTestMethodReference(isSmart)
        is FunctionReferenceImpl -> this.isPestTestFunction(isSmart)
        else -> false
    }
}

private val testNames = setOf("it", "test", "todo", "describe", "arch")
fun FunctionReferenceImpl.isPestTestFunction(isSmart: Boolean = false): Boolean {
    if (this.canonicalText !in testNames) return false
    if (!isSmart) return true
    if (this.resolveLocal().isNotEmpty()) return false
    return PhpIndex.getInstance(project).getFunctionsByName(this.canonicalText).any { function ->
        PEST_CALL_TYPES.isConvertibleFromGlobal(project, function.type)
    }
}

fun FunctionReferenceImpl.isPestBeforeFunction(): Boolean {
    return this.canonicalText == "beforeEach"
}

fun FunctionReferenceImpl.isPestAfterFunction(): Boolean {
    return this.canonicalText == "afterEach"
}

private val allPestNames = setOf("it", "test", "todo", "beforeEach", "afterEach", "dataset", "describe", "arch")
fun FunctionReferenceImpl.isAnyPestFunction(): Boolean {
    return this.canonicalText in allPestNames
}

fun FunctionReferenceImpl.isDescribeFunction(): Boolean {
    return this.canonicalText == "describe"
}


fun MethodReference.isPestTestMethodReference(isSmart: Boolean = false): Boolean {
    return when (val reference = classReference) {
        is FunctionReferenceImpl -> reference.isPestTestFunction(isSmart)
        is MethodReference -> reference.isPestTestMethodReference(isSmart)
        is FieldReference -> reference.isPestTestMethodReference(isSmart)
        else -> false
    }
}

fun FieldReference.isPestTestMethodReference(isSmart: Boolean = false): Boolean {
    return when (val reference = classReference) {
        is FunctionReferenceImpl -> reference.isPestTestFunction(isSmart)
        is MethodReference -> reference.isPestTestMethodReference(isSmart)
        is FieldReference -> reference.isPestTestMethodReference(isSmart)
        else -> false
    }
}

fun PsiFile.getRoot(): List<PsiElement> {
    val element = this.firstChild

    return element.children.filterIsInstance<PhpNamespace>()
        .mapNotNull { it.statements }
        .getOrElse(
            0
        ) { element }
        .children
        .filterIsInstance<Statement>()
        .mapNotNull { it.firstChild }
}

private fun FunctionReferenceImpl.getDescribeBodyElements(): List<PhpPsiElement> {
    val closure = (this.parameters.getOrNull(1) as? PhpExpression)?.firstChild as? Function
    val body = closure?.children?.filterIsInstance<GroupStatement>()?.firstOrNull()
    return body?.statements?.mapNotNull { it.firstChild }?.filterIsInstance<PhpPsiElement>() ?: emptyList()
}

/**
 * Traverses elements and recursively enters describe blocks, collecting items via the collector function.
 */
internal fun <T> collectFromDescribeBlocks(
    elements: List<PhpPsiElement>,
    collector: (PhpPsiElement) -> T?
): List<T> {
    val result = mutableListOf<T>()

    for (element in elements) {
        collector(element)?.let { result.add(it) }

        val funcRef = element as? FunctionReferenceImpl
        if (funcRef != null && funcRef.isDescribeFunction()) {
            result.addAll(collectFromDescribeBlocks(funcRef.getDescribeBodyElements(), collector))
        }
    }

    return result
}

fun PsiFile.getPestTests(isSmart: Boolean = false): Set<FunctionReference> {
    return collectFromDescribeBlocks(this.getRootPhpPsiElements()) { element ->
        if (element.isPestTestReference(isSmart)) element as? FunctionReference else null
    }.toSet()
}

internal fun PsiFile.getTopLevelPestTests(isSmart: Boolean = false): List<FunctionReference> {
    return this.getRootPhpPsiElements()
        .filter { it.isPestTestReference(isSmart) }
        .filterIsInstance<FunctionReference>()
}

internal fun FunctionReference.getDirectNestedPestTests(isSmart: Boolean = false): List<FunctionReference> {
    val describe = this.getInitialFunctionReference() as? FunctionReferenceImpl ?: return emptyList()
    if (!describe.isDescribeFunction()) return emptyList()

    return describe.getDescribeBodyElements()
        .filter { it.isPestTestReference(isSmart) }
        .filterIsInstance<FunctionReference>()
}
