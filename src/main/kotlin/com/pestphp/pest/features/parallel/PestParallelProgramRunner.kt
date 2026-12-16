package com.pestphp.pest.features.parallel

import com.intellij.execution.ExecutionException
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunProfile
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RunnerSettings
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.execution.runners.GenericProgramRunner
import com.intellij.execution.runners.RunContentBuilder
import com.intellij.execution.testframework.sm.runner.SMTestProxy.SMRootTestProxy
import com.intellij.execution.testframework.sm.runner.ui.SMTRunnerConsoleView
import com.intellij.execution.ui.RunContentDescriptor
import com.intellij.notification.NotificationType
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.util.NlsSafe
import com.intellij.openapi.util.Version
import com.jetbrains.php.PhpBundle
import com.jetbrains.php.config.commandLine.PhpCommandSettings
import com.jetbrains.php.config.commandLine.PhpCommandSettingsBuilder
import com.jetbrains.php.phpunit.PhpUnitUtil
import com.jetbrains.php.testFramework.PhpTestFrameworkSettingsManager
import com.jetbrains.php.testFramework.PhpTestFrameworkVersionCache
import com.jetbrains.php.testFramework.run.PhpParallelTestingUtils
import com.pestphp.pest.PestBundle
import com.pestphp.pest.configuration.PestRerunProfile
import com.pestphp.pest.configuration.PestRunConfiguration
import com.pestphp.pest.configuration.PestVersionDetector
import com.pestphp.pest.PEST_FRAMEWORK_TYPE
import com.pestphp.pest.statistics.PestUsagesCollector
import org.jetbrains.annotations.ApiStatus
import java.util.Collections

private val PEST_PARALLEL_ARGUMENTS_LEGACY = listOf("--parallel", "--log-teamcity", "php://stdout", "--no-progress")
private const val TEAMCITY_OPTION = "--teamcity"
private val PEST_PARALLEL_ARGUMENTS = listOf("--parallel")
private val PEST_PARALLEL_VIA_PARATEST_FROM_VERSION = Version(4, 6, 0)

@ApiStatus.Internal
class PestParallelProgramRunner : GenericProgramRunner<RunnerSettings>() {
    companion object {
        const val RUNNER_ID: String = "PestParallelRunner"
    }

    override fun canRun(executorId: String, profile: RunProfile): Boolean =
        executorId == PestParallelTestExecutor.EXECUTOR_ID && profile is PestRunConfiguration

    override fun doExecute(state: RunProfileState, environment: ExecutionEnvironment): RunContentDescriptor? {
        PestUsagesCollector.logParallelTestExecution(environment.project)

        val executionResult = if (environment.runProfile is PestRerunProfile) {
            state.execute(environment.executor, this)
        } else {
            val runConfiguration = environment.runProfile as? PestRunConfiguration
                ?: throw ExecutionException(PestBundle.message("PEST_PARALLEL_IS_NOT_SUPPORTED_FOR_SELECTED_RUN_PROFILE"))
            val command = createPestParallelCommand(runConfiguration)
            runConfiguration.checkAndGetState(environment, command)?.execute(environment.executor, this)
        }
        if (executionResult == null) throw ExecutionException(PhpBundle.message("execution.result.is.null"))
        val contentDescriptor = RunContentBuilder(executionResult, environment).showRunContent(environment.contentToReuse)
        postprocessExecutionResult(contentDescriptor, environment, PestBundle.message("PARALLEL_TESTING_IS_SUPPORTED_FROM_VERSION_2"))
        return contentDescriptor
    }

    override fun getRunnerId(): String = RUNNER_ID

    fun getArguments(runConfiguration: PestRunConfiguration): List<String> = getPestParallelArguments(runConfiguration)
}

internal fun createPestParallelCommand(runConfiguration: PestRunConfiguration): PhpCommandSettings {
    FileDocumentManager.getInstance().saveAllDocuments()
    val interpreter = runConfiguration.interpreter ?: throw ExecutionException(PhpCommandSettingsBuilder.getInterpreterNotFoundError())
    return runConfiguration.createCommand(
        interpreter,
        mutableMapOf(),
        if (executeInParallel(runConfiguration)) mutableListOf() else getPestParallelArguments(runConfiguration).toMutableList(),
        false
    )
}

fun postprocessExecutionResult(
    contentDescriptor: RunContentDescriptor,
    environment: ExecutionEnvironment,
    @NlsSafe versionRequirement: String,
) {
    val processHandler = contentDescriptor.processHandler
    processHandler?.addProcessListener(object : ProcessListener {
        override fun processTerminated(event: ProcessEvent) {
            val executionConsole = contentDescriptor.executionConsole as? SMTRunnerConsoleView ?: return
            val rootProxy = executionConsole.resultsViewer.root as? SMRootTestProxy ?: return
            if (rootProxy.isEmptySuite && !rootProxy.isTestsReporterAttached) {
                handleEmptySuite(environment, versionRequirement)
            }
        }
    })
}

private fun handleEmptySuite(
    environment: ExecutionEnvironment,
    @NlsSafe versionRequirement: String,
) {
    val profile = environment.runProfile as PestRunConfiguration
    val project = profile.project
    val interpreter = profile.interpreter ?: return
    val config = PhpTestFrameworkSettingsManager.getInstance(project).getOrCreateByInterpreter(
        PEST_FRAMEWORK_TYPE, interpreter, profile.getBaseFile(null, interpreter), true
    ) ?: return

    val version = if (!interpreter.isRemote) {
        PestVersionDetector.instance.getVersion(project, interpreter, config.executablePath)
    } else {
        null
    }

    createAndShowNotification(environment, versionRequirement, version)
}

private fun createAndShowNotification(
    environment: ExecutionEnvironment,
    @NlsSafe versionRequirement: String,
    version: String?,
) {
    PhpUnitUtil.getNotificationGroup().createNotification(
        versionRequirement,
        NotificationType.ERROR
    ).apply {
        version?.let {
            setTitle(PestBundle.message("CURRENT_PEST_VERSION_IS", it))
        }
        setSuggestionType(true)
        notify(environment.project)
    }
}

internal fun executeInParallel(runConfiguration: RunConfiguration): Boolean {
    return runConfiguration is PestRunConfiguration && runConfiguration.pestSettings.pestRunnerSettings.parallelTestingEnabled
}

fun addParallelArguments(runConfiguration: PestRunConfiguration, command: PhpCommandSettings) {
    if (executeInParallel(runConfiguration)) {
        PestUsagesCollector.logParallelTestExecution(runConfiguration.project)
        command.addArguments(getPestParallelArguments(runConfiguration))
    }
}

/**
 * Drops `--teamcity` from a [command] that writes the TeamCity log to stdout: Pest 4.5.0 and newer forward it to ParaTest,
 * which then prints every message a second time.
 */
@ApiStatus.Internal
fun removeTeamCityOptionForLegacyArguments(command: PhpCommandSettings) {
    if (Collections.indexOfSubList(command.arguments, PEST_PARALLEL_ARGUMENTS_LEGACY) >= 0) {
        command.arguments.removeAll { it == TEAMCITY_OPTION }
    }
}

private fun getPestVersion(runConfiguration: PestRunConfiguration): Version? {
    val interpreter = runConfiguration.interpreter ?: return null
    if (interpreter.isRemote) return null
    val baseFile = runConfiguration.getBaseFile(null, interpreter)
    val config = PhpTestFrameworkSettingsManager.getInstance(runConfiguration.project)
                     .getOrCreateByInterpreter(PEST_FRAMEWORK_TYPE, interpreter, baseFile, true) ?: return null
    return try {
        val versionString = PestVersionDetector.instance.getVersion(runConfiguration.project, interpreter, config.executablePath)
        PhpTestFrameworkVersionCache.setCache(runConfiguration.project, config, versionString)
        PhpTestFrameworkVersionCache.getCachedVersion(runConfiguration.project, config)
    }
    catch (_: ExecutionException) {
        null
    }
}

private fun getPestParallelArguments(runConfiguration: PestRunConfiguration): List<String> =
    if (supportsParaTestMode(runConfiguration)) PEST_PARALLEL_ARGUMENTS
    else PEST_PARALLEL_ARGUMENTS_LEGACY

private fun supportsParaTestMode(runConfiguration: PestRunConfiguration): Boolean =
    getPestVersion(runConfiguration)?.let { it >= PEST_PARALLEL_VIA_PARATEST_FROM_VERSION } == true

internal fun createPestParallelDurationListener(
    env: ExecutionEnvironment,
    runConfiguration: PestRunConfiguration,
): ProcessListener? =
    if (env.executor is PestParallelTestExecutor || executeInParallel(runConfiguration)) {
        PhpParallelTestingUtils.createManualDurationStrategyListener()
    } else {
        null
    }