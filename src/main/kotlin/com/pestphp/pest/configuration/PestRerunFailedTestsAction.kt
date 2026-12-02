package com.pestphp.pest.configuration

import com.intellij.execution.Executor
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.execution.runners.ProgramRunner
import com.intellij.execution.testframework.actions.AbstractRerunFailedTestsAction
import com.intellij.execution.testframework.sm.runner.SMTRunnerConsoleProperties
import com.intellij.openapi.ui.ComponentContainer
import com.intellij.psi.PsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.jetbrains.php.composer.configData.ComposerConfigManager
import com.jetbrains.php.config.commandLine.PhpCommandSettings
import com.pestphp.pest.PestBundle
import com.pestphp.pest.features.parallel.PestParallelProgramRunner
import com.pestphp.pest.features.parallel.createPestParallelDurationListener
import com.pestphp.pest.isPestTestReference
import com.pestphp.pest.notifications.OutdatedNotification
import com.pestphp.pest.toPestTestRegex
import org.jetbrains.annotations.ApiStatus

/**
 * Adds support for rerunning failed tests
 */
@ApiStatus.Internal
class PestRerunFailedTestsAction(
    componentContainer: ComponentContainer,
    properties: SMTRunnerConsoleProperties
) : AbstractRerunFailedTestsAction(componentContainer) {
    override fun getRunProfile(environment: ExecutionEnvironment): MyRunProfile? {
        val profile = myConsoleProperties.configuration

        if (profile !is PestRunConfiguration) {
            return null
        }

        val runConfiguration: PestRunConfiguration = profile
        return object : MyRunProfile(runConfiguration), PestRerunProfile {
            override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState? {
                val peerRunConfiguration = this.peer as PestRunConfiguration
                val project = peerRunConfiguration.project
                val interpreter = peerRunConfiguration.interpreter ?: return null

                val failed = getFailedTests(project)
                    .asSequence()
                    .filter { it.isLeaf }
                    .filter { it.parent != null }
                    .map { it.getLocation(project, GlobalSearchScope.allScope(project)) }
                    .mapNotNull { it?.psiElement }
                    .filter { it.isPestTestReference() }
                    .toList()

                val clone: PestRunConfiguration = peerRunConfiguration.clone() as PestRunConfiguration

                // If there are no failed tests found, it's prob.
                // because it's an pest version before the new printer
                if (failed.isEmpty()) {
                    OutdatedNotification().notify(
                        project,
                        PestBundle.message("NO_FAILED_TESTS_FOUND")
                    )

                    return peerRunConfiguration.getState(
                        environment,
                        clone.createCommand(
                            interpreter,
                            mutableMapOf(),
                            mutableListOf(),
                            false
                        ),
                        createPestParallelDurationListener(environment, peerRunConfiguration)
                    )
                }

                val command: PhpCommandSettings = clone.createCommand(
                    interpreter,
                    mutableMapOf(),
                    getArgumentsFromRunner(environment.runner, peerRunConfiguration),
                    false
                )

                val rootPath = ComposerConfigManager.getInstance(project).getConfig(null as PsiElement?)?.parent?.path ?: command.workingDirectory

                command.addArgument(createFailedTestsFilterArgument(failed, rootPath))

                return peerRunConfiguration.getState(
                    environment,
                    command,
                    createPestParallelDurationListener(environment, peerRunConfiguration)
                )
            }
        }
    }

    init {
        init(properties)
    }

    private fun getArgumentsFromRunner(pestProgramRunner: ProgramRunner<*>, runConfiguration: PestRunConfiguration): MutableList<String> {
        return when (pestProgramRunner) {
            is PestParallelProgramRunner -> pestProgramRunner.getArguments(runConfiguration).toMutableList()
            else -> mutableListOf()
        }
    }
}

/**
 * Returns the `--filter` argument that selects [failedTests] in one Pest run.
 * Each test regex is relative to [rootPath].
 */
internal fun createFailedTestsFilterArgument(failedTests: List<PsiElement>, rootPath: String): String {
    val testcases = failedTests.mapNotNull { it.toPestTestRegex(rootPath) }
        .reduce { result, testName -> "$result|$testName" }
    return "--filter=/$testcases/"
}
